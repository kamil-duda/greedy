# Static analysis of our own code

What `make sast` reports about the code in this repository, and why each finding stays. Vulnerabilities of libraries and images are in [vulnerabilities.md](vulnerabilities.md).

OpenGrep runs on the host, and nothing of the project leaves the machine. The rules are those of `github.com/semgrep/semgrep-rules` at the commit that the `Makefile` names (`SAST_RULES_COMMIT`), so that two scans of the same code say the same. Their license, the Semgrep Rules License 1.0, allows internal use but no distribution, which is why they are fetched into `build/` and not kept here. Every file that git knows or would add is scanned, tests included, but for the data in `golden/` and `datasets/`.

## Last scan

| Date | OpenGrep | Rules | Result |
|---|---|---|---|
| 2027-01-01 | 2.3.0 | `8e3789b` (2026-12-14) | 442 files, 13 findings, none of them in the application's code |

## Findings

| Rule | Where | Severity of the rule | Why it stays |
|---|---|---|---|
| `detected-bcrypt-hash` | `docs/operations.md`, how to give a lost admin the password `admin` again | error | No secret: the page says which password it is, and the same statement makes the account change it at the next login. |
| `detect-insecure-websocket` | `BrowserStack.kt` (test) | error | The test talks to the browser in a container on the same machine; Playwright's server has no TLS. |
| `unencrypted-socket` | `TusTestClient.kt`, `LoginIT.kt` (tests) | warning | The tests write a request by hand and send it to the app on `127.0.0.1`, for one to break it off halfway. |
| `set-pipefail` | `docker/spark/Dockerfile`, the checksum of the JDBC driver | warning | Before the pipe is an `echo` of a fixed text, which cannot fail. What follows it is `sha256sum -c`, and its failure stops the build. |
| `prefer-copy-over-add` | `docker/spark/Dockerfile`, the JDBC driver | info | `ADD` fetches the file from Maven Central, which `COPY` cannot, and the next line checks it against its checksum. |
| `dockerfile-source-not-pinned` | `docker/spark/Dockerfile`, `apache/spark` | info | True: the image is pinned by its tag and not by a digest, so a tag that is published again would be taken. `make trivy` scans what was taken. |
| `generic-api-key` | `app/gradle.lockfile`, `test-support/gradle.lockfile` | info | False positive: the line names the library `detekt-api`. |
| `unquoted-variable-expansion-in-command` | `docker/stack/check.sh` (3), `docker/stack/smoke.sh` (1): `$COMPOSE` | info | On purpose: the variable can be two words, `docker compose`. |

Two files are read only in part, because OpenGrep's grammar of Kotlin stumbles over one line in each: `LargeObjects.kt` (a `return` without a value) and the test `RuleTableIT.kt`.

## What it cannot see

- **Little is known about Kotlin.** About a dozen rules are for Kotlin, half of them about weak ciphers and hashes, and none follows data from a request into a query, a path or a page. The rules for Java and Spring, which do, do not read Kotlin. For Scala there are about thirty, five of which follow data. No finding in the app's code therefore says little about it. Rules of our own for Kotlin are not planned (owner, 2027-01-01).
- OpenGrep itself does follow data between the functions of a file, in Kotlin and in Scala, through arguments and through what a function returns; checked with rules written for it. It misses Kotlin functions written as an expression (`fun name() = source()`).
- What the rules leave open was looked at by hand on 2027-01-01: every SQL statement of the app is made of fixed text, and what comes from a user goes in as a parameter. The one number put into a statement, the id of a dataset in `JdbcDatasets`, is a `Long`. When the app starts, `afterMigrate.sql` also puts the passwords of two database roles into a statement; they come from whoever runs the app, and `DatabasePasswords` checks them first.

## How to keep it

At the end of every phase, and when the rules are updated:

1. Run `make sast`. Fix a finding, or give it a row that says why it stays; delete the rows of findings that are gone.
2. To update the rules, put a newer commit of the branch `release` into `SAST_RULES_COMMIT` (`git ls-remote https://github.com/semgrep/semgrep-rules refs/heads/release`), and read whether their license has changed.
