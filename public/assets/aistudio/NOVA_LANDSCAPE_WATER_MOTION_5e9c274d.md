# LUMA: landscape water motion (MOTION ONLY)

Rules: This changes only the animation of the existing landscape pill. Do not add, remove, move or rename any option, screen, text or feature. Do not touch portrait animations, the island's contents, settings or placement options. No fake functionality. If the build fails, say so. Never claim an APK was made if it was not.

## What to change
Applies when the phone is sideways and the pill rests on the camera, when an alert opens the island at the top, and when it goes back.

1. **Slower, softer travel.** Use about 1.8x the normal response time for the position, size and corner-radius springs, and a little more damping. No snapping. When Reduce motion is on, keep it instant and skip the effect below.
2. **Liquid neck.** Keep a small round "drop" fixed on the camera spot (diameter = the pill thickness). While the island moves away, join the drop and the island with a thin liquid neck (a metaball, a smooth blend of two shapes). The neck stretches, thins and lets go. On the way back, the drop catches the island and merges into it.
   - Drop size = pill thickness x sqrt(smoothstep(1 - distance / 300dp)), where distance is from the island centre to the camera spot.
   - The neck reaches at most 2.6 x (island end radius + drop radius).
   - Use a Compose Path (or a RenderEffect if the minimum SDK allows). No new saved state: use the distance only.
3. **Content.** While moving, the text and icons blur slightly and fade, then clear when the island settles. Same on the way back.
4. **Both directions use the same code.**

## Build and report
Build for real. Show the APK path and size. Report: done / not done, whether you used a Path or a RenderEffect, the minimum Android version it needs, and confirm that no option, screen or text was added, removed or renamed. Do not say it looks like the preview until it has run on a device.
