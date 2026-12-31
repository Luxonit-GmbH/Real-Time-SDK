# Luxonit fork of the LSEG Real-Time SDK

Luxonit builds and publishes the Java edition in `Java/`. The C/C++ edition comes from upstream and is not built here.
`master` is an upstream release plus the Luxonit commits. Read [the workflow README](.github/workflows/README.MD) before
you change a workflow, make a release or take over a new upstream release.

`release-1.1` is the maintenance branch for the versions 1.1.x. It is 2.4.1.L2 with fixes for the item requests of the ETA
Java watchlist and the setting `MaxOpenWindow`. These changes are not on `master` yet.

This repository is public. Keep internal information, credentials and customer data out of files, commits and pull requests.

## Build and test

Run Gradle in `Java/`, on Windows with `gradlew.bat`. The CI uses JDK 21, the classes are built for Java 8.

```
./gradlew assemble
./gradlew luxonitDist -PprojectVersion=1.0.0
./gradlew :Eta:Converter:test "-PtestsOnly=*.JsonRealConverterTest" "-PvmArgs=-Duser.language=en"
```

- The published modules are `Eta:Core`, `Eta:ValueAdd`, `Eta:ValueAddCache`, `Eta:Converter`, `Eta:AnsiPage` and `Ema:Core`.
- All test suites together take about two hours and share fixed TCP ports. Run single classes locally, never two test runs
  at the same time, and leave the full run to the CI.
- `testsOnly` and `testsExcept` take test class patterns, separated by commas.
- `vmArgs` as above is needed on a machine with a decimal comma.

## Changes

- Luxonit build logic belongs in `Java/gradle/luxonit.gradle`, not in the upstream build files.
- Every Luxonit change is rebased onto each new upstream release. Keep changes to upstream files small, do not reformat
  them, and keep the line endings of each file. Upstream uses both LF and CRLF.
- The Java packages stay `com.refinitiv`. Only the Maven group ids and artifact ids differ from upstream.
- A changed SDK behaviour needs a test that fails without the change.

## Known problems, not fixed

- If an application closes the connection in its callback for the status "Request timeout", `dispatch` throws a
  `NullPointerException` in `WlItemHandler.requestTimeout()`, because `Watchlist.close()` has already removed the reactor.
  This is an upstream problem, tested with 2.4.0.G1, 2.4.1.L1 and 2.4.1.L2. When you fix it, also clear
  `_requestTimeoutList` in `WlItemHandler.clear()`, otherwise a request can get into the next connection.

## Git and GitHub

- One change is one commit on `master`: squash every pull request. Do not merge upstream into `master`, rebase instead.
- This is a fork, so `gh` and the GitHub website may choose the upstream repository for a pull request. Always use
  `-R Luxonit-GmbH/Real-Time-SDK`.
- `CHANGELOG.md` is generated from the commit subjects. Do not edit it, write a clear subject instead.
- A push to `master` cancels a running Java CI of `master`. Add `[skip ci]` to the commit message if the change does not
  affect the Java build.
- Published versions cannot be replaced. A mistake in a release needs a new version.
