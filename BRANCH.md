# m0-guardrails (chrpng fork)

Fork of eried/eucplanet, based on its `main`. This branch adds safety checks
and CI before any new features. Nothing visible changes in the app.

## Worked on

- Lock safety: a lock is refused when the newest wheel reading is too old to trust (about 1 s at the default poll rate), so a fading link can't lock a moving wheel on an old 0 km/h. Unlock is never blocked.
- Test that lists every packet type the app can send to an InMotion V12 HS and fails on any new one, so ride-critical settings can't be changed by accident.
- Fork CI: unit tests, lint and a debug APK on every push, plus on-device tests in an emulator. The upstream branch workflow skips on forks.

## Please test

- **V12 HS:** connect, then lock and unlock from the dashboard while standing still. Both should work as before. Lock should be refused while riding.
