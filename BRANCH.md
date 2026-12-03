# m1-reconnect (chrpng fork)

Fork of eried/eucplanet, based on its `main`, stacked on `m1-v12-sim`. Adds
reconnect after a wheel power cycle to the simulator, with tests.

## Worked on

- Simulated V12 HS (Service Mode, scan screen "Simulate"): live data, light, horn, speed limits, lock and unlock, built from the app's V12 layouts.
- Journey test: connect, model detection, live data, dashboard controls, lock with the auth step, wheel switched off.
- A simulated wheel can be switched off and on: the app sees the drop, hunts for the wheel, and reconnects on its own. Covered by an on-device test.

## Please test

- **Anyone with Service Mode on:** connect to "Virtual InMotion V12 HS", check that speed, battery and temperatures move, then try light, horn and lock.
- **V12 HS riders:** switch the real wheel off and on while connected. The app should reconnect without a tap, like the simulator does in the test.
