# Luxonit builds of the Java RTSDK

| Workflow | Runs on | Publishes |
| --- | --- | --- |
| `gradle.yml` (Java CI) | push to any branch, pull request to `master` | snapshot, for example `3.10.1.1-my-branch-SNAPSHOT` |
| `release.yml` (Java Release) | published GitHub release with a `v*` tag | release, for example tag `v1.0.0` gives `1.0.0` |
| `changelog.yml` | push to `master`, published release | pull request that updates `CHANGELOG.md` |
| `java-test.yml` | called by the first two | test reports |

The snapshot version starts with `ext.SpecificationVersion` from `Java/build.gradle`.
All Luxonit build logic is in `Java/gradle/luxonit.gradle`, which `Java/build.gradle` applies with one line.

## Branches and versions

`master` is an upstream release plus the Luxonit commits. Squash every pull request, so that each change stays one commit.

Luxonit releases have their own version numbers. The jar manifests keep the upstream version, for example `3.10.1.1`,
which is also what the SDK reports at runtime.

| Luxonit | Upstream |
| --- | --- |
| `v1.0.0`, `v1.0.1` | `Real-Time-SDK-2.4.1.L1`, also tagged `v0.0.0`, where the changelog starts |
| `master` | `Real-Time-SDK-2.4.1.L2` |

A fix for an older release starts from its tag, for example `git switch -c fix-1.0 v1.0.1`.

### Upgrade to a new upstream release

We rebase the Luxonit commits, for example from L2 to L3:

1. Get the upstream tag: `git fetch https://github.com/Refinitiv/Real-Time-SDK.git tag Real-Time-SDK-2.4.1.L3`
2. Create the branch: `git switch -c upgrade-2.4.1.L3 master`
3. Rebase it: `git rebase --onto Real-Time-SDK-2.4.1.L3 Real-Time-SDK-2.4.1.L2`
4. Push the branch and wait for a green Java CI. Start it by hand if the last commit contains `[skip ci]`.
5. Replace `master`: `git push --force-with-lease origin upgrade-2.4.1.L3:master`. A pull request cannot do this.
   Every other clone then has to reset its `master`.
6. Add a `connect` line to `changelog.yml` and update the table above. If there was no release since the last upgrade,
   replace the last `connect` line instead.

Do not use **Sync fork** on GitHub: it merges whatever is on the upstream `master`, released or not.

## Secrets

The names are the same as in our fastutil fork.

| Secret | Value |
| --- | --- |
| `MAVEN_GROUP_ID` | required, `com.luxonit.refinitiv` |
| `MAVEN_SNAPSHOTS_REPOSITORY_URL` | optional, default is GitHub Packages of this repository |
| `MAVEN_STAGING_REPOSITORY_URL` | optional, default is GitHub Packages of this repository |

`MAVEN_GROUP_ID` replaces `com.refinitiv` in the upstream group ids, so `com.refinitiv.ema:ema` becomes
`com.luxonit.refinitiv.ema:ema`. The Java packages do not change. Maven and Gradle do not see the two as the same
library, so exclude `com.refinitiv.*` in a project that also gets the upstream jars through another dependency.

GitHub Packages accepts only lowercase artifact ids, so three of them differ from upstream: `etavalueadd`,
`etavalueaddcache` and `etajconverter`.

The workflows log in to the repository with the `GITHUB_TOKEN` of the run. That token can only publish to the
GitHub Packages of this repository, so the URLs must not point to the packages of another one.

## Tests

The suites take about two hours in a row and share fixed TCP ports. `java-test.yml` therefore splits them into parts
with a runner each, the longest takes about half an hour. Some network tests are timing-sensitive, so a failed test runs
up to two more times. A failed EMA test can leave its server open, and then the rest of its class fails with
`Address already in use`. The retry runs in a new JVM, where the ports are free again. More than 30 failures in a part
are not retried.

`JsonRealConverterTest` fails on a machine with a decimal comma. Add `"-PvmArgs=-Duser.language=en"` there.

## Local build

```
cd Java
./gradlew luxonitDist -PprojectVersion=1.0.0
```

The jars and POMs are in `Java/build/luxonit-dist`. The first build downloads the RTSDK-BinaryPack from the
upstream release. It has its own LSEG license, so the workflows do not publish anything from it.
