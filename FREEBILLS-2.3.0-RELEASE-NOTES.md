# FreeBills 2.3.0

- Use the configured production AdMob banner and interstitial units in signed release builds; retain Google's test units in debug builds.
- Bound Firebase ID-token acquisition during cloud startup so a stalled token request cannot hold the startup sync indefinitely.
- Increment Android version to 2.3.0 (versionCode 20210).

Before publishing, verify all three subscription base plans are Active and available in India in Play Console. Test purchases with a configured license tester and verify purchase acknowledgement, restore, renewal, cancellation and expiry behavior. The Play Console configuration and real-device UPI payment flow must be verified separately; CI cannot validate a bank mandate.