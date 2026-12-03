# m1-v12-sim (chrpng fork)

Fork of eried/eucplanet, based on its `main`. This branch adds a simulated
InMotion V12 HS and tests for the main V12 rider journey.

## Worked on

- Simulated V12 HS (Service Mode, scan screen "Simulate"): live data, light, horn, speed limits, lock and unlock, built from the app's V12 layouts.
- Journey test: connect, model detection, live data, dashboard controls, lock with the auth step, wheel switched off.

## Please test

- **Anyone with Service Mode on:** connect to "Virtual InMotion V12 HS", check that speed, battery and temperatures move, then try light, horn and lock.
- **V12 HS riders:** compare a real ride's dashboard with the simulator. Anything that reads differently is a parser bug worth a capture.
