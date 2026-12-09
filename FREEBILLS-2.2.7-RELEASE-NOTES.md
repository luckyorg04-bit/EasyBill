# FreeBills 2.2.7 release candidate

- Removes cloud backup synchronization from the blocking startup path.
- Keeps local preference and app-lock readiness checks before the first app frame.
- Keeps cloud backup work in the background; transient cloud sync failures no longer replace the main app with an error screen.
- Ensures banner requests are gated by consent and a successfully loaded Play subscription entitlement.
- Immediately destroys interstitial preloading when a paid subscription is detected.
- Applies the supplied FreeBills launcher icon.
- Keeps the existing application ID `com.ghostgroup.freebills2`.

Release artifacts must pass signing fingerprint verification, unit tests and lint before being published.