# main (chrpng fork)

Fork of eried/eucplanet, based on its `main`. The app connects when the wheel
powers on, even when it is not running, and can start music when it connects.

## Worked on

- Settings, Connection: "Connect when the wheel powers on" (Android 13+). Android pairs the app with your last wheel once, then wakes the app to connect whenever that wheel turns on. Off by default.
- Never reconnects a wheel you have moved on from, never while already connected, and holds off while the scan screen is open.
- Settings, Automations, Music control: "Play music when the wheel connects", with Spotify or the last used player. Off by default.
- Plays once per ride, only on headphones or Bluetooth, not while music is already on, not during Legal Mode lockdown, and not again after a short dropout.
- Starts the chosen player the way the Flic "start music" action does (its media browser, then its own button), so a closed Spotify should wake.

## Please test

- **V12 HS riders on Android 13+:** turn it on with the wheel on and nearby, and confirm Android's pairing dialog. Then close the app, swipe it away, power the wheel off and on. It should connect within a few seconds.
- **Phone makers with strict battery savers (Samsung, Xiaomi, OnePlus):** say whether it still wakes after the phone has sat idle for an hour.
- **Spotify riders:** with Spotify fully closed, turn on "Play music when the wheel connects", power on the wheel with headphones connected. Music should start.
