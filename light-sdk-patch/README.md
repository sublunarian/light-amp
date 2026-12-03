# light-sdk-patch

Every change Amp makes to Light's SDK, as one patch file per area, applied to
the pristine `light-sdk` submodule. The build applies the whole set
automatically when the submodule is clean (see `settings.gradle.kts`) and then
*leaves it applied*, so the sources you read and debug are the sources that
built. `scripts/sdk-patches.sh` has `apply` / `revert` / `check` / `regen`.

Two kinds of change live here, and the distinction is the whole point:

- **SDK PATCH** — additive and meant to be upstreamed to
  [lightphone/light-sdk](https://github.com/lightphone/light-sdk). These stay
  until Light merges an equivalent.
- **SPIKE** (files prefixed `spike-`) — deliberately outside the SDK's rules,
  possible only because the sandbox plugin exempts SDK modules from source
  validation. These are deleted before any store submission. Full revert steps
  are in [tool/docs/SDK-PATCHES.md](../tool/docs/SDK-PATCHES.md).

None today: Amp builds on the pristine SDK, as a Tool Library build must.
The last four (the runtime-permission helper and the transfer, colour and
LightOS-version spikes) went on 3 Dec 2026; see
[tool/docs/SDK-PATCHES.md](../tool/docs/SDK-PATCHES.md). The mechanism stays,
for a patch tried locally before it is proposed upstream.

## Working on a patch

Edit the files inside `light-sdk/` directly — the applied state is the normal
state — then fold the result back into its patch:

```sh
scripts/sdk-patches.sh regen spike-display-color.patch
```

`check` tells you which patch a stray submodule edit belongs to (everything
`ok` except the one you touched). A patch must touch only files no other patch
touches; that is what keeps `apply` order-independent and `regen` safe.

## Moving the submodule pin

```sh
scripts/sdk-patches.sh revert          # pristine again
git -C light-sdk checkout <new-sha>
./gradlew :tool:assembleRelease        # auto-applies; fails loudly on drift
```

A patch that no longer applies is rebased by hand: apply what survives, re-make
the rest against the new sources, `regen`. Never resolve drift by weakening
what the patch does — [no silent fallbacks](../tool/docs/ARCHITECTURE.md).
