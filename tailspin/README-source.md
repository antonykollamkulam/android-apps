# Tailspin

Tailspin is similar to [Freefall](https://github.com/walidboulanouar/freefall), but for the phone. You ask, it looks at the screen, and it taps and types.

Freefall does that on a computer. Tailspin does it on an Android phone, on the phone itself. It is not Freefall, and it is not made by Freefall's author.

It is not on the Play Store. You install the APK.

## What it does

Two ways to ask, in one app:

- **On the phone.** Type a request, or speak one. Tailspin reads the screen and taps and types.
- **From an assistant on another computer.** The computer is not on your Wi-Fi and has no cable to the phone. The phone calls out, picks up a task the assistant left, does it, and posts a status and a description of the screen. A screenshot is sent only when the accessibility tree is empty and the mailbox accepts the image.

You choose the apps it may work with. It will not read or tap an app you have not turned on. It says so when a task needs one of those apps. Opening an allowed app from the home screen is fine. Inside an app you allowed, it can open, read, tap, type, scroll, and go back.

You also choose phone features, in **Phone features**: volume, brightness, Wi-Fi, Bluetooth, flashlight, rotation, Do Not Disturb, camera, notifications, quick settings, home, back, and recents. A feature that is off is refused. Android does not let an app turn Wi-Fi or Bluetooth on or off by itself, so those open the system panel. Brightness, rotation, Do Not Disturb, and the flashlight need the permission Android asks for.

Before a tap that would send, post, delete, pay, purchase, or share, and before it types into a password or code field, it stops and asks you on the phone. Nothing happens until you tap **Allow once**. That tap is yours. The request cannot approve itself. **Stop** is on the Tailspin screen, on a red button over other apps while it is working, and on the notification. Any of those, or saying "stop", ends the current action, stops listening, and cancels a stuck model call. It stays stopped until you tap **Run**, **Speak**, or turn **Listen** on again. If you touch the screen while it is working, it pauses. A new request changes direction. Your input wins.

It can point, circle, or leave a note on the screen without tapping. Ask where something is, then ask it to do it. **Clear pointer and notes** removes the mark. Replies show on the screen. **Spoken replies** reads them aloud on the phone, and you can turn that off. It does not save screen images, video, or microphone audio.

Version 1.5.0. It targets the current Android SDK (API 37) and runs on Android 11 and later. A Pixel 9 on a current release is the phone it was built for. The download is a signed release build. It is not a debug build, and it is not debuggable. The Android package id stays `app.phoneagent`.

## Install the APK

You need the file `Tailspin-1.5.0.apk`.

1. Copy it onto the phone, or download it in the phone's browser.
2. Open the file. Android asks you to allow this install. Allow it.
3. Open **Tailspin**.

If Android says the app is blocked, open Settings, Apps, Special app access, Install unknown apps, and allow the app you opened the file with (Files, Chrome, or whatever you used). Then open the APK again.

Check the file if you want to. In a terminal, in the folder that contains the APK:

```bash
sha256sum Tailspin-1.5.0.apk
```

The 1.5.0 build published with this project is:

```
7016afc65628b470d07ccb4fe82c2a03008efc53d83e5dc3620248a84a7f1335
```

## Set it up

### 1. Turn on accessibility

Tailspin has to read the screen and tap. Android only allows that through an accessibility service, and only you can turn it on. The app cannot switch it on by itself.

1. In Tailspin, tap **Setup**, then **Enable accessibility**.
2. On Android 13 and later the switch is sometimes greyed out for a sideloaded app. If it is: Settings, Apps, Tailspin, the three-dot menu, **Allow restricted settings**. Go back to Accessibility and try again.
3. Settings, Accessibility, **Tailspin**, turn it on.
4. Read what Android shows you and confirm.

The system description says the same thing as this page: it only works in apps you allow, and it asks before it sends, posts, deletes, or pays. Turn the service off on that same screen any time.

### 2. Choose the apps it may work with

1. Tap **Allowed apps**.
2. Turn on only the apps you want it to read and use.
3. Leave the rest off.

If a request needs an app that is off, Tailspin refuses and names that app. It does not open it, read it, or tap inside it. It also does not read or tap its own screens, so it cannot approve its own confirmation or change the list by itself.

The home screen is not an allowed app. Tailspin will not read the other icons there. It can still open an app you allowed.

### 3. Ask on the phone

Type a request and tap **Run**. For example:

```
open Calculator then read the screen
```

```
tap 1 then tap + then tap 2
```

```
scroll down
```

```
go back
```

**Speak** uses the phone's speech recognizer. You can type in the same session, including while a task is running. A finished local command, such as scroll or volume, can start from partial speech before you finish the sentence. Side remarks such as "yeah" or "did you see that" are ignored. Say "Tailspin" first, or say a real request after you tap **Speak**. If this phone has no recognizer, Tailspin says so and you type instead. Long-press the Tailspin icon and tap **Ask** to start a session.

**Dry run** shows the planned steps and does not tap. **Spoken replies** is on until you turn it off. The words stay on the phone. No audio file is saved.

| Command | What it does |
| --- | --- |
| `open <app>` | Opens an allowed app |
| `tap <text>` | Taps a control with that text |
| `type <text>` | Types. A password or code field waits for you |
| `scroll up` / `scroll down` | Scrolls, with no model call |
| `go back` | Back inside an allowed app, or anywhere if Back is a selected phone feature |
| `go home` | Home, only if Home is a selected phone feature |
| `read the screen` | Describes an allowed app |
| `where is dark mode` | Points at the control and does not tap |
| `write check the total` | Draws that label on top of the screen. It does not type it into the app |
| `enlarge the note` | Makes the marks larger |
| `recolour red` | Changes the mark colour. The app underneath stays as it is |
| `erase` | Removes the last mark |
| `swipe left` | Swipes inside an allowed app |
| `undo` | Taps Undo only when that app is showing it |
| `pause the video` / `play` / `seek forward` | Uses a control on the allowed app that is open. It does not use the system media buttons |
| `circle dark mode` | Draws a circle and does not tap |
| `can you turn it on for me` | Taps the control it just pointed at |
| `note check the total` | Leaves a note on the screen |
| `clear` | Clears the pointer, circle, or note |
| `volume up` and the other phone phrases | Uses a phone feature you turned on |
| `book train ticket` | Asks where, then searches in an allowed Google app or browser and continues in IRCTC |
| `stop` | Halts the task. The same as the Stop button |

Join steps with `then` or a new line. A request this list does not cover needs a model.

### Model

Open **Model** and pick Gemini, Grok, OpenAI, or Claude. Save that provider's own API key. The key is stored in the Android Keystore on the phone. It is not in this repository and it is not written to the log. Tailspin does not sign you up for a paid plan. Simple commands stay on the phone with no model. A remote task that is already a list of steps also skips the model. When a model is used, Tailspin reads the reply as it arrives and runs each command as soon as that line is finished. It does not wait for the rest of the reply. Custom instructions on that screen are added only when a model plans a request. They do not turn off confirmations.

Action speed is **Deliberate**, **Balanced**, or **Fast**. That is how long Tailspin waits after an action. The model names on the screen are wired. A provider is not described as tested until a request with your key succeeds.

Scroll, back, home, and opening an allowed app can start while you are still talking. Tailspin answers out loud with a short line and keeps going. Say "the second one" or "go back" and it uses the screen it already saw.

It reads the accessibility tree and sends a model only the part that changed, as short lines. Invisible, duplicate, and decorative items are left out. A password is never copied into that description. If nothing relevant changed, it does not call the model. Simple commands use no model at all. A screenshot is not taken when the tree can describe the screen. If pixels are needed, the crop is sampled down in one pass only when that is faster than sending the crop as it is, and that work does not hold up the next tap or the spoken reply. The image is not saved on the phone. There is no telemetry. The only network call, apart from a model you chose, is the mailbox you configured.

Say **book train ticket**. Tailspin asks "Where?" and waits. If Google is installed and allowed, it searches there. If Google is not installed, it searches in an allowed browser. If neither is on the phone, it says so and does not search. Google and IRCTC have to be allowed, or it names the one that is off and does not open it. If the phone offers a saved IRCTC login, Tailspin taps that suggestion and does not read the password. If nothing is offered, it waits for you to type it. A code from IRCTC waits for you too. It does not pay until you tap **Allow once**.

### 4. Pair a remote assistant

The phone makes the connection. Nothing dials the phone.

The mailbox is [ntfy](https://ntfy.sh), a free public service. No account and no subscription. You can point the phone at another ntfy server, including one you run yourself (`tools/ntfy_mailbox.py` is a small one for a desk). The server address is in the app, not in this repository.

The two topic names and the task key are the secret. Tailspin creates them on the phone and stores them only there. They are not in this repository, and the app does not write them into its log. Do not commit them, and do not post a screenshot of the Remote screen.

A task has to include the task key. Someone who only knows the inbox topic, or who guesses at a key, cannot queue an action. The phone checks the key before it runs anything.

1. Open **Remote assistant**.
2. Leave the server as `https://ntfy.sh`, or type another ntfy base URL. Save.
3. Copy the inbox topic and the outbox topic to the assistant. An optional access token stays on the phone and is sent as `Authorization: Bearer ...` when you fill it in.
4. Turn on **Listen for tasks**. Leave the notification up. **Stop** on that notification halts the task and turns listening off until you start Tailspin again.
5. Tap **Allow background running** if the phone is dozing and tasks arrive late.

The assistant sends a task (use the inbox topic from the phone):

```bash
curl -H "Title: task" \
  -d '{"id":"1","key":"YOUR_TASK_KEY","command":"open Calculator then read the screen"}' \
  https://ntfy.sh/YOUR_INBOX_TOPIC
```

Or it sends steps it already planned:

```bash
curl -H "Title: task" \
  -d '{"id":"2","key":"YOUR_TASK_KEY","steps":[{"op":"open","app":"Calculator"},{"op":"tap","text":"1"},{"op":"describe"}]}' \
  https://ntfy.sh/YOUR_INBOX_TOPIC
```

Steps are `open` (`app`), `tap` (`text`), `type` (`text`), `scroll` (`direction` is `up` or `down`), `back`, `home`, `describe`, `screenshot`, `wait` (`ms`), `feature` (`feature` and `direction`), `guide` (`text` and `direction` of `point`, `circle`, or `note`), and `clear`. A command this list does not cover is planned with the model you picked, if that key is saved.

The assistant reads the result (use the outbox topic):

```bash
curl -s "https://ntfy.sh/YOUR_OUTBOX_TOPIC/json?poll=1&since=30s"
```

Each result is one JSON line. `title` is `result:<id>`. The message body has `status`, `message`, and `screen` (a description of an allowed app, or the reason it refused). `status` is `ok`, `refused`, `waiting_for_confirmation`, `cancelled`, `stopped`, `paused`, or `error`.

Tailspin reads the accessibility tree and re-reads it only when the screen changes. Scroll, back, and home run on the phone as soon as they are decided. It does not call a model for those. A full screenshot is taken only when that tree is empty, and only for an app you allowed. It is not taken on every step, and it is never taken from an app you left off. There is no telemetry. The phone does not keep the image.

A screenshot, when the tree was empty and the mailbox accepts it, is a following message titled `screenshot:<id>`. The public ntfy server sometimes refuses a large image. The words in `screen` are always sent. `screenshot` in the JSON is `omitted`, `attempted`, or `rejected`.

While the phone is waiting for you to allow a send, post, delete, or pay, it posts `waiting_for_confirmation` and then the final result.

**New topics** throws away the old names. Update the assistant or it will write to a topic the phone is no longer reading.

### 5. Confirmation and stop

Before it taps a control labelled send, post, delete, pay, purchase, share, or the same kind of word (buy, transfer, checkout, forward), and before it types into a password, PIN, or verification-code field, Tailspin puts a full-screen **Wait** on the phone. **Allow once** lets that one action happen. **Cancel**, the back key, or a minute of silence cancels it. Nothing is tapped or typed until you allow it. The app cannot tap **Allow once** for you.

**Stop** is on the main screen, on the red button over other apps, on the **Wait** screen, and on the notification. It ends the action that is running, stops listening, and cancels a stuck model call. It stays stopped until you tap **Run**, **Speak**, or turn **Listen** on again. If you touch the screen while a task is running, Tailspin pauses and does not take the next step. Touching the screen does not turn listening off.

## Limits

- Tailspin is not as fast as Skydive. After it opens an app it continues once that window is up and has settled, instead of waiting out a fixed long delay. A model line still has to arrive over the network before that line can run.
- Play, pause, and seek work only when that control is visible in an app you allowed. Undo works only when the app shows Undo. Opening a named video is `open` the app, then `tap` the title. This build was not checked inside a video player.
- Speech needs a recognizer on the phone. Many emulators, and some phones, do not have one. Partial speech can start a finished local command early. A longer sentence still waits until the recognizer finishes.
- Wi-Fi and Bluetooth open the system panel. Brightness and rotation need permission to change system settings. Do Not Disturb needs notification policy access. The flashlight needs the camera permission and a flash. Opening the camera does not allow taps inside the camera app unless that app is in Allowed apps.
- Tailspin does not keep screen images, video, or microphone audio. A remote result can still include one image in the mailbox message when the accessibility tree was empty. The phone drops that image after sending.
- The phone has to be awake enough to tap. A task turns the screen on. Battery savers can still delay the mailbox poll. Allow background running if that happens.
- A screenshot is sent only when the accessibility tree is empty. When the tree has the screen, that description is the result.
- Public ntfy.sh can refuse a screenshot. You still get the screen description.
- Settings, the installer, and permission dialogs are refused unless you turn those apps on in Allowed apps.
- The APK is signed with a key that is not in this repository. A later build installs over this one only when it is signed with that same key. Otherwise uninstall Tailspin first, then install the new APK. Uninstalling clears the topics and the allowlist.

## Build from source

Android SDK platform 37.2, build-tools 37, and JDK 17 or 21.

```bash
export ANDROID_HOME="$HOME/android-sdk"
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

The APK is `app/build/outputs/apk/release/app-release.apk`. The release key lives in `keystore/`, which is gitignored.

`sandbox/` is a tiny second app with Send, Post, Delete, and Pay buttons, for checking the confirmation screen. It is not something you need on a real phone.

## Credits

The screen model and the accessibility-tree reader are adapted from [OpenPhoneUse](https://github.com/joungminsung/OpenPhoneUse) (MIT, Copyright 2026 joungminsung). See `THIRD_PARTY_NOTICES.md`. Tailspin is not that project.

Other on-device agents (Orca, A11yPilot, and others) were read while choosing what to reuse. Their code is not included.

## License

MIT. See `LICENSE`.
