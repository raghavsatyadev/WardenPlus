# Security policy

WardenPlus changes secure Android settings, so security problems matter more than usual. Please report them privately.

## Supported versions

Only the [latest release](https://github.com/raghavsatyadev/WardenPlus/releases/latest) gets fixes. Fixes ship as a new patch release.

## Reporting a problem

**Don't open a public issue.** Instead:

1. Open [Report a vulnerability](https://github.com/raghavsatyadev/WardenPlus/security/advisories/new) on this repository.
2. Describe the problem, the WardenPlus and Android versions, and the steps to reproduce it.
3. Attach a proof of concept if you have one.

Once a fix is released, the advisory is published with credit to you, unless you'd rather stay anonymous.

## What counts

- Anything that could leave a setting switched off after WardenPlus should have restored it.
- Another app using WardenPlus to change settings, or abusing its `WRITE_SECURE_SETTINGS` grant.
- Problems with how releases are built, signed or published.

An app that still detects Developer options or an accessibility service while WardenPlus runs is not a security problem. Open a regular [bug report](https://github.com/raghavsatyadev/WardenPlus/issues/new/choose) for that.

## Checking a release

Every release lists the SHA-256 of its APK in `SHA256SUMS.txt`. Check a download with `sha256sum -c SHA256SUMS.txt`, and the signer with `apksigner verify --print-certs WardenPlus-<version>.apk`. Android refuses to update WardenPlus with an APK signed by a different key.
