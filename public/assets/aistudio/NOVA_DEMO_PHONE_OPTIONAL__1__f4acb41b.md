# LUMA — DEMO PHONE IN THE APP (OPTIONAL, separate from the theme)

Do this only after NOVA_THEME_ONLY.md has built. Do not change any feature, option or setting. Only the place where the demo island is shown changes.
Rules: no fake features. Show the real build result, APK path and size.

## Demo phone inside the app (Live preview, Home, Appearance, Position and size, Animation, Demo centre)
Match `luma-demo-phone-rotate.png`.
- The island demo does NOT sit at the top of the real screen. It lives in a card (r24, surface #1c1c1e, padding 12) that shows a small phone mockup: rounded body, dark lock-screen wallpaper with date and big clock, its own status row and its own island, home bar at the bottom.
- Card header: left = state caption (Idle, Compact, Resting, Open ...) in 13sp grey. Right = segmented control `Portrait | Land L | Land R` (selected = #636366 fill, white text).
- Card footer: left = "Tap the pill on the demo phone to interact" (12sp grey). Right = text button "Rotate 90°" in accent blue.
- In portrait the mockup shows only the TOP part of the phone (about 330 of its 872 units high: status row, island, date and clock), clipped at the bottom with a soft fade. No home bar. The card is about 312dp tall. In landscape the whole phone is shown.
- Landscape turns ONLY the little phone (animate width/height + rotation, about 500ms, ease-out). The real LUMA screen stays portrait. Never call `requestedOrientation` or rotate the app for this; use a Compose `graphicsLayer` or swap the mockup's width and height.
- The mockup is the same island composable at a smaller scale (`Modifier.scale` or a scaled `Canvas`), drawn on top of the mock wallpaper. Gestures (tap, hold, swipe) must work on it through the scale.
- The camera cutout in the mockup moves with the rotation: top centre in portrait, left (Land L) or right (Land R) in landscape, using the user's saved camera position.
- Demo is demo: buttons below the card (Notification, Message, Music, Call ...) play on the mockup only. They never touch the real overlay.
- Keep the existing orientation controls where they are. The card's segmented control is an extra shortcut to the same setting.
- Screens with a card: Home (short card), Live preview, Appearance, Position and size, Animation, Demo centre. Other screens have no card.
- **It must never be blank.** The mockup always draws, in this order: wallpaper (dark blue gradient), status row (time left, icons right), the island, the date line ("Thursday, 10 Dec") and the big clock. If the island has nothing to show, it shows the idle pill. Draw the full-size phone and clip it with `Modifier.clipToBounds()` on the card's stage, then lay a vertical gradient (transparent to #1c1c1e, over the lower 40%) on top. Do NOT clip or mask the scaled phone itself, because on some phones that renders empty.
- **Demos play here.** Tapping Notification, Message, Music, Call, Charging, Navigation and the rest in Demo centre, Home or Live preview plays the real island composable on the mockup, with all its animations, in portrait and in landscape.
- **Live things show here too.** When LUMA is switched on and a real live activity exists (music playing, a call, navigation, a timer), the same island shows it on the mockup as a read-only preview. This needs no new permission and sends nothing anywhere. Demo events never touch the real overlay, and real events never start a demo.
- All status-bar space: content starts 50dp below the top, because the real status bar is still visible above.


## Check before you report
1. Portrait: status row, island, date and clock are visible on every screen that has the card.
2. Landscape (Land L and Land R): the whole phone shows, the island rests at the camera edge and the demos play.
3. Tapping a demo button animates the mockup island, not the real overlay.
4. The app itself never rotates.
Report each check as passed / failed. Do not claim it passed unless you ran it.
