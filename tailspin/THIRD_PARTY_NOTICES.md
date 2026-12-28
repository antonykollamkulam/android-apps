# Third-party notices

## OpenPhoneUse

The screen model and accessibility-tree reader under `app/src/main/java/app/phoneagent/perception/`
are adapted from [OpenPhoneUse](https://github.com/joungminsung/OpenPhoneUse).

Copyright (c) 2026 joungminsung

MIT License. The license text is the same as `LICENSE` in this repository, with the copyright
holder above.

Tailspin is not OpenPhoneUse. The allowlist, the on-phone commands, the confirmation screen,
and the outbound mailbox are not part of that project.

Tap, typing, and scrolling follow the same accessibility actions as OpenPhoneUse's
`AccessibilityDeviceController` (click a clickable parent, then a short gesture; set text on the
focused field). That code was rewritten here rather than copied whole.
