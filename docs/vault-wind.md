# Vault explosion handling

Base 1dbc10d. Preserve the vault, contents and notifications for non-destructive
explosions. Preserve existing destruction policy for destructive explosions.
First test all four Paper explosion outcomes, then gate the primary vault listener
before lookup and removal. Check the secondary vault and bed warning separately.

## Evidence and review

A baseline policy mirroring the unconditional listener failed both KEEP and
TRIGGER_BLOCK checks. Both destructive outcomes passed. The listener now returns
before any lookup, removal, drop or notification for non-destructive outcomes.
The separate SecondVaultListener already filters its protected blocks.

JDK 25, Gradle 9.1.0, test --tests '*Vault*' shadowJar passed 103 tests with
zero skips. Logs red.log and green.log in Tests job 20261224-060556-VaultWind-84f8c080.
This tests policy and vault regressions, without a live wind burst. Check both
player and breeze charges on an isolated server, verify contents and compare TNT.
No retroactive restoration. Local 3.0.0 development artifact only. Do not stage
over SMP 3.0.67. Verify release ancestry and a fresh version first.
