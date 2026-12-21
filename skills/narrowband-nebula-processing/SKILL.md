---
name: Narrowband nebula processing
description: >-
  Use when processing a stacked smart-telescope FITS (Dwarf 3, Seestar etc.) of
  an emission or dark nebula shot through a duo-band / dual-narrowband (Ha +
  OIII) filter, e.g. Horsehead, Flame, Rosette, Orion, Heart, Veil, North
  America.
---
# Narrowband (Ha + OIII) nebula processing

A deterministic pipeline that invents nothing. Run it in Python on the box, in a venv, plus any CLI tools that install headless. Do heavy runs in a background worker.

## Hard rules
- Process only the original data. No generative AI: no AI upscaling, GAN or diffusion synthesis, invented stars or detail, pasted-in images, or diffraction spikes. Keep exact star positions and the real shape of the object.
- Work in float32 throughout. Never downscale the master.
- Export an uncompressed uint16 RGB TIFF and a 32-bit FITS. Add a PNG preview and a JPG at quality 95 or higher. Social crops (e.g. 1080x1350) are extras.
- The sky should be a smooth deep charcoal-black, not crushed pure black.
- Final images stand alone: no comparison split, border or text labels.
- Get the stacked FITS (on Dwarf 3, the `stacked-16_*.fits` in the session's `DWARF_RAW_*` folder, via USB or the app's FITS download), not the app JPG. Use vendor AI outputs such as Stellar Studio only as a comparison.

## 0. Assess first
Inspect with astropy:
- NAXIS1/2/3, channel order, BITPIX, BZERO/BSCALE, and header metadata (exposure, gain, frame count, filter).
- Background noise and any gradients.
- Star shapes: round or trailed.
- Which target features show after a quick stretch.

Write ASSESSMENT.md with an honest prediction of the final.

## 1. Environment
- Check for astropy, numpy, photutils, scipy, scikit-image, tifffile and opencv, and install any that are missing into the venv.
- Check for siril-cli, starnet++ and graxpert, and use whichever are present or installable.

## 2. Linear calibration and gradient removal (before any stretch)
- Load as float32, normalised to [0,1] while respecting BZERO/BSCALE, without clipping faint signal.
- Remove the sky gradient per channel with photutils `Background2D` plus `SigmaClip` (or siril `subsky` / `graxpert -cli`).
- Mask stars and bright emission first, so real nebulosity isn't subtracted as sky.
- Crop the stacking edge borders.

## 3. Star separation
- If StarNet is available, split into starless and stars-only layers and process the nebula separately, so bright stars (e.g. Alnitak) don't bloat.
- Otherwise, build a star and highlight protection mask with a high-sigma threshold plus `scipy.ndimage.binary_dilation`.

## 4. Bicolour channel mixing (Hubble-inspired)
- Take Ha from the red channel and OIII from the green and blue channels.
- Use tunable weights `w_ha_red`, `w_oiii_blue`, `w_synth_green`, and `blue_gain`:
  - R emphasises Ha, with a touch of OIII for warm balance.
  - G starts at `0.22*Ha + 0.78*OIII`, for natural transitions that aren't muddy or neon green.
  - B emphasises OIII and reflection or ionised regions.
- If OIII is pure noise for the target, say so and lean on a natural Ha-dominant rendering instead of amplifying noise.
- Offer a natural-colour HO version as well, when wanted.

## 5. Stretch and detail
- Stretch with a Generalised Hyperbolic Stretch (tunable D, B, SP, LP, HP) or asinh plus a midtone transfer curve, so faint dark-nebula contrast emerges without blowing out highlights.
- Apply gentle Richardson-Lucy deconvolution (`skimage.restoration.richardson_lucy`, PSF sigma about 1.0 to 1.5 px, low iteration count).
- Apply subtle edge-aware denoise. Check for ringing around bright stars and for a plastic look.
- Recombine the stars with a screen or linear-add blend at a controlled intensity.

## 6. Framing
- Detect, or take explicitly, `center_x`/`center_y` and `crop_w`/`crop_h` so the main target is centred.
- Note if centring cuts off a neighbouring object, e.g. the Flame beside the Horsehead.

## 7. Report
- The exact crop coordinates, channel weights and stretch parameters.
- Checks for NaN, inf and clipping, with the fraction of pixels at 0 and at 1 per channel.
- Each step, with whether it was done exactly, which tool was used, and any deviation with the reason.
- A frank note on what detail is real.
