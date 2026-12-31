# m2-music-starter (chrpng fork)

Fork of eried/eucplanet, based on its `main`. Starts the rider's music when
the wheel connects.

## Worked on

- Settings, Automations, Music control: "Play music when the wheel connects", with Spotify or the last used player. Off by default.
- Plays once per ride, only on headphones or Bluetooth, not while music is already on, not during Legal Mode lockdown, and not again after a short dropout.
- Starts the chosen player the way the Flic "start music" action does (its media browser, then its own button), so a closed Spotify should wake.

## Please test

- **Spotify riders:** turn it on, connect headphones, then power on the wheel. Spotify should start within a few seconds, even if it was closed.
- **Everyone:** switch the wheel off and on mid-ride after pausing. The music should stay paused.
