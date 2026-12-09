SIM / Emergency Config Info
===========================

A minimal, single-screen Android app that displays the SIM subscriptions and the
emergency-number configuration stored on the phone. It reads only local telephony
state; it makes no network connections.

How it works
------------

- On launch it requests the `READ_PHONE_STATE` runtime permission. If the
  permission is denied, an alert explains that nothing can be shown and the app
  exits.
- It reads the active SIM subscriptions via `SubscriptionManager` and the
  emergency-number list via `TelephonyManager.getEmergencyNumberList()`.
- All data is re-read and re-rendered once per second while the screen is in the
  foreground.

What it shows
-------------

For each SIM slot:

- Slot index, stored carrier/display name and MCC-MNC (e.g. `SIM Slot 0: 3 AT (232-05)`).
- Subscription ID, display name and country ISO.
- The emergency numbers reported for that subscription. For each number:
  - the service categories it belongs to — `POLICE`, `AMBULANCE`, `FIRE`,
    `MARINE_GUARD`, `MOUNTAIN_RESCUE`, `MIEC`, `AIEC`;
  - the sources it is reported from — `SIM`, `Net` (network signaling), `DB`
    (database), `Modem` (modem config), `Def` (default). The same number is
    reported once per source by the OS; all source bits are merged into one line,
    so a single line can show several sources. `src?` marks a number reported with
    no recognized public source;
  - any service URNs (e.g. `urn:service:sos.ambulance`), when present.

If no SIM is present, the app says so.

Version
-------

The version is derived from the git tag, mirroring the `open-rmbt-client-cli`
reference project (`git describe --tags --always --dirty`). When there is no tag
or no git repository, the version is the clear dummy `0.0.0`. The version is
shown in the in-app **Info** dialog.

Build
-----

```sh
./gradlew :app:assembleDebug -Dorg.gradle.java.home="C:/Program Files/Android/Android Studio2/jbr"
```

Release signing is optional and documented in [signing/README.txt](signing/README.txt);
the signing keys are never committed.

Author
------

Dietmar Zlabinger

License
-------

This source code is licensed under the Apache License, Version 2.0, found in the
[LICENSE](LICENSE) file.
