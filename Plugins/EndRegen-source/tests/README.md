# Disposable server checks

These checks use the separate ignored `test/plan-26.3` server, bound to loopback. They need the matching dependency tree in `test/pikmin-build`, the original locally supplied DropHead jar and built custom plugin jars. No live configuration or Discord credential is copied. Never install the harness or Discord stub on a real server.

From the repository root with Java 25 and Python:

```sh
python Plugins/EndRegen-source/tests/run_server_checks.py build-checks
python Plugins/EndRegen-source/tests/run_server_checks.py normal
python Plugins/EndRegen-source/tests/run_server_checks.py discovery
python Plugins/EndRegen-source/tests/run_server_checks.py controls
python Plugins/EndRegen-source/tests/run_server_checks.py probe
python Plugins/EndRegen-source/tests/run_server_checks.py drops
python Plugins/EndRegen-source/tests/run_server_checks.py messages
```

The `crash` mode deliberately terminates this disposable server process during block clearing. Run `recovery` immediately afterward against the same test folder. For the no-network Discord test, run `build-discord-stub` followed by `discord`. Other modes remove that test stub. The parent process has a timeout and sends a normal stop command when it expires. The test log is `test/plan-26.3/console.log`; look for PASS lines and any `[PlanChecks] FAIL` entry.

The harness covers DropHead profiles, bridge damage paths, native decor placement and EndRegen operations. JUnit logic tests live separately under `src/test/java` and run during plugin builds. A real player's skin rendering and actual Discord delivery remain client/connection acceptance checks.
