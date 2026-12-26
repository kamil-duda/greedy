# Register of vulnerabilities

What the security scans report, and what it means for this application. The scanners know the libraries but not how we use them; that part is added here by hand, for every finding.

## Last scans

| Scan | Date | Commit | Result |
|---|---|---|---|
| `make audit` (OSV-Scanner 2.7.0, lockfiles) | 2026-12-26 | `f31f261` | 87 findings in `spark-rules`, `test-support` and `build-logic`, none in `app` |
| `make trivy` (Trivy 0.77.0, repository and images, High and Critical) | 2026-12-26 | `f31f261` | 18 in the lockfiles, 33 in `greedy-app:dev`, 72 in `greedy-spark:4.3.0`, 185 and one secret in `postgres:18.6`; a finding counts once for every file or package it is in |

Together 155 different vulnerabilities and one secret, in 96 entries.

## Findings

Sorted by our severity, then by the scanner's. Each id leads to its entry below.

| Id | Package | Scanner severity | Is false positive | Our severity |
|---|---|---|---|---|
| [libxml2 (7)](#libxml2) | `libxml2` 2.12.7+dfsg+really2.9.14-2.1+deb13u3 | critical 9.8 | false | low |
| [krb5, library (4)](#krb5-library) | `libkrb5-3` 1.21.3-5+deb13u1 | high 8.2 | false | low |
| [CVE-2026-89407](#cve-2026-89407) | `jackson-core` 2.21.2 | high 7.5 | false | low |
| [CVE-2026-50560](#cve-2026-50560) | `netty-codec-http2` 4.2.13.Final | medium 6.9 | false | low |
| [CVE-2026-47244](#cve-2026-47244) | `netty-codec-http2` 4.2.13.Final | medium 5.3 | false | low |
| [CVE-2026-45674](#cve-2026-45674) | `netty-resolver-dns` 4.2.13.Final | critical 10.0 | false | none |
| [CVE-2026-47691](#cve-2026-47691) | `netty-resolver-dns` 4.2.13.Final | critical 10.0 | false | none |
| [Go in gosu (30)](#go-in-gosu) | `stdlib` 1.24.6 | critical 10.0 | false | none |
| [CVE-2022-46337](#cve-2022-46337) | `derby` 10.16.1.1 | critical 9.8 | false | none |
| [CVE-2026-10050](#cve-2026-10050) | `jetty-security` 12.1.8 | critical 9.1 | false | none |
| [CVE-2026-2332](#cve-2026-2332) | `jetty-http` 9.4.58.v20250814 | critical 9.1 | false | none |
| [CVE-2026-75595](#cve-2026-75595) | `netty-handler` 4.2.13.Final | critical 9.1 | false | none |
| [CVE-2026-84939](#cve-2026-84939) | `freemarker` 2.3.32 | critical 9.1 | false | none |
| [shadow](#shadow) | `passwd` 1:4.17.4-2 | high 8.8 | false | none |
| [systemd](#systemd) | `libsystemd0` 257.13-1~deb13u1 | high 8.8 | true | none |
| [CVE-2024-7254](#cve-2024-7254) | `protobuf-java` 3.19.6 | high 8.7 | false | none |
| [CVE-2026-43871](#cve-2026-43871) | `libthrift` 0.16.0 | high 8.7 | false | none |
| [CVE-2026-48586](#cve-2026-48586) | `libthrift` 0.16.0 | high 8.7 | false | none |
| [CVE-2026-56745](#cve-2026-56745) | `netty-codec-http` 4.2.13.Final | high 8.7 | false | none |
| [CVE-2026-59901](#cve-2026-59901) | `netty-codec-compression` 4.2.13.Final | high 8.7 | false | none |
| [CVE-2026-68494](#cve-2026-68494) | `jackson-core` 2.21.2 | high 8.7 | false | none |
| [CVE-2026-93452](#cve-2026-93452) | `snappy-java` 1.1.10.8 | high 8.7 | false | none |
| [sqlite (6)](#sqlite) | `libsqlite3-0` 3.46.1-7+deb13u2 | high 8.5 | false | none |
| [gnupg](#gnupg) | `gnupg` 2.4.7-21+deb13u1 | high 8.4 | true | none |
| [zlib](#zlib) | `zlib1g` 1:1.3.dfsg+really1.3.1-1+b1 | high 8.3 | false | none |
| [CVE-2026-102554](#cve-2026-102554) | `guava` 32.0.0-jre | high 8.2 | false | none |
| [CVE-2026-142242](#cve-2026-142242) | `jjwt-impl` 0.13.0 | high 8.2 | false | none |
| [CVE-2026-24400](#cve-2026-24400) | `assertj-core` 3.27.6 | high 8.2 | false | none |
| [CVE-2026-44249](#cve-2026-44249) | `netty-handler` 4.2.13.Final | high 8.1 | false | none |
| [CVE-2026-54512](#cve-2026-54512) | `jackson-databind` 2.21.2 | high 8.1 | false | none |
| [CVE-2026-54513](#cve-2026-54513) | `jackson-databind` 2.21.2 | high 8.1 | false | none |
| [apt](#apt) | `apt` 2.4.14 | high 8.1 | false | none |
| [util-linux (4)](#util-linux) | `util-linux` 2.41.5-0+deb13u1 | high 7.9 | false | none |
| [glibc (2)](#glibc) | `libc6` 2.35-0ubuntu3.15 / 2.41-12+deb13u4 | high 7.8 | false | none |
| [ncurses](#ncurses) | `ncurses-bin` 6.5+20250216-2 | high 7.8 | false | none |
| [CVE-2026-108106](#cve-2026-108106) | `snappy-java` 1.1.10.8 | high 7.5 | false | none |
| [CVE-2026-45416](#cve-2026-45416) | `netty-handler` 4.2.13.Final | high 7.5 | false | none |
| [CVE-2026-50010](#cve-2026-50010) | `netty-handler` 4.2.13.Final | high 7.5 | false | none |
| [CVE-2026-55831](#cve-2026-55831) | `netty-codec-http` 4.2.13.Final | high 7.5 | false | none |
| [CVE-2026-55833](#cve-2026-55833) | `netty-codec-http` 4.2.13.Final | high 7.5 | false | none |
| [CVE-2026-56740](#cve-2026-56740) | `jline-remote-telnet` 3.29.0 | high 7.5 | false | none |
| [CVE-2026-56741](#cve-2026-56741) | `jline-remote-telnet` 3.29.0 | high 7.5 | false | none |
| [CVE-2026-56819](#cve-2026-56819) | `netty-codec-http2` 4.2.13.Final | high 7.5 | false | none |
| [CVE-2026-68497](#cve-2026-68497) | `jackson-databind` 2.21.2 | high 7.5 | false | none |
| [CVE-2026-77422](#cve-2026-77422) | `jline-builtins` 3.29.0 | high 7.5 | false | none |
| [CVE-2026-77423](#cve-2026-77423) | `jline-builtins` 3.29.0 | high 7.5 | false | none |
| [CVE-2026-89425](#cve-2026-89425) | `jackson-core` 2.21.2 | high 7.5 | false | none |
| [CVE-2026-91776](#cve-2026-91776) | `jackson-databind` 2.21.2 | high 7.5 | false | none |
| [CVE-2026-91777](#cve-2026-91777) | `jackson-databind` 2.21.2 | high 7.5 | false | none |
| [CVE-2026-93451](#cve-2026-93451) | `snappy-java` 1.1.10.8 | high 7.5 | false | none |
| [Go in the buildpack's helper (5)](#go-in-the-buildpacks-helper) | `stdlib` 1.27.4 | high 7.5 | false | none |
| [krb5, server programs (13)](#krb5-server-programs) | `libkrb5-3` 1.21.3-5+deb13u1 | high 7.5 | true | none |
| [openssl (2)](#openssl) | `openssl` 3.5.7-1~deb13u3 | high 7.5 | false | none |
| [perl](#perl) | `perl` 5.40.1-6+deb13u1 | high 7.5 | false | none |
| [zstd](#zstd) | `zstd` 1.5.7+dfsg-1 | high 7.5 | false | none |
| [CVE-2026-106451](#cve-2026-106451) | `lz4-java` 1.11.0 | high 7.3 | false | none |
| [CVE-2026-43869](#cve-2026-43869) | `libthrift` 0.16.0 | high 7.3 | false | none |
| [acl](#acl) | `libacl1` 2.3.2-2+b1 | high 7.1 | false | none |
| [dpkg](#dpkg) | `dpkg` 1.22.22 | high 7.1 | false | none |
| [ssl-cert-snakeoil.key](#ssl-cert-snakeoilkey) | `ssl-cert` | secret, no score | false | none |
| [CVE-2026-34479](#cve-2026-34479) | `log4j-core` 2.17.1 | medium 6.9 | true | none |
| [CVE-2026-34480](#cve-2026-34480) | `log4j-core` 2.17.1 | medium 6.9 | false | none |
| [CVE-2026-59899](#cve-2026-59899) | `netty-codec-http` 4.2.13.Final | medium 6.9 | false | none |
| [CVE-2026-59900](#cve-2026-59900) | `netty-codec-http2` 4.2.13.Final | medium 6.9 | false | none |
| [CVE-2026-75596](#cve-2026-75596) | `netty-handler` 4.2.13.Final | medium 6.9 | false | none |
| [CVE-2026-45673](#cve-2026-45673) | `netty-resolver-dns` 4.2.13.Final | medium 6.8 | false | none |
| [CVE-2026-53914](#cve-2026-53914) | `kotlin-gradle-plugin` 2.3.21 | medium 6.7 | false | none |
| [CVE-2025-48924](#cve-2025-48924) | `commons-lang3` 3.16.0 | medium 6.5 | false | none |
| [CVE-2026-54518](#cve-2026-54518) | `jackson-databind` 2.21.2 | medium 6.5 | false | none |
| [CVE-2026-56746](#cve-2026-56746) | `netty-codec-http` 4.2.13.Final | medium 6.5 | false | none |
| [CVE-2026-59888](#cve-2026-59888) | `jackson-databind` 2.21.2 | medium 6.5 | false | none |
| [CVE-2026-59889](#cve-2026-59889) | `jackson-databind` 2.21.2 | medium 6.5 | false | none |
| [CVE-2026-59903](#cve-2026-59903) | `netty-codec-http` 4.2.13.Final | medium 6.5 | false | none |
| [CVE-2026-59949](#cve-2026-59949) | `lz4-java` 1.11.0 | medium 6.5 | false | none |
| [GHSA-mhm7-754m-9p8w](#ghsa-mhm7-754m-9p8w) | `jackson-databind` 2.21.2 | medium 6.5 | false | none |
| [CVE-2025-68161](#cve-2025-68161) | `log4j-core` 2.17.1 | medium 6.3 | false | none |
| [CVE-2026-34477](#cve-2026-34477) | `log4j-core` 2.17.1 | medium 6.3 | false | none |
| [CVE-2026-49844](#cve-2026-49844) | `log4j-api` 2.17.1, 2.25.4 | medium 6.3 | false | none |
| [CVE-2026-59898](#cve-2026-59898) | `netty-codec-http` 4.2.13.Final | medium 6.3 | false | none |
| [CVE-2026-116590](#cve-2026-116590) | `snappy-java` 1.1.10.8 | medium 5.9 | false | none |
| [CVE-2026-59921](#cve-2026-59921) | `netty-codec-http` 4.2.13.Final | medium 5.7 | false | none |
| [CVE-2026-83557](#cve-2026-83557) | `jackson-databind` 2.21.2 | medium 5.6 | false | none |
| [CVE-2026-106450](#cve-2026-106450) | `lz4-java` 1.11.0 | medium 5.3 | false | none |
| [CVE-2026-106452](#cve-2026-106452) | `lz4-java` 1.11.0 | medium 5.3 | false | none |
| [CVE-2026-106453](#cve-2026-106453) | `lz4-java` 1.11.0 | medium 5.3 | false | none |
| [CVE-2026-19032](#cve-2026-19032) | `jackson-databind` 2.21.2 | medium 5.3 | false | none |
| [CVE-2026-48043](#cve-2026-48043) | `netty-codec-http2` 4.2.13.Final | medium 5.3 | false | none |
| [CVE-2026-50020](#cve-2026-50020) | `netty-codec-http` 4.2.13.Final | medium 5.3 | false | none |
| [CVE-2026-54514](#cve-2026-54514) | `jackson-databind` 2.21.2 | medium 5.3 | false | none |
| [CVE-2026-54515](#cve-2026-54515) | `jackson-databind` 2.21.2 | medium 5.3 | false | none |
| [CVE-2026-54516](#cve-2026-54516) | `jackson-databind` 2.21.2 | medium 5.3 | false | none |
| [CVE-2026-54517](#cve-2026-54517) | `jackson-databind` 2.21.2 | medium 5.3 | false | none |
| [CVE-2026-73508](#cve-2026-73508) | `netty-codec-dns` 4.2.13.Final | medium 5.3 | false | none |
| [CVE-2026-77310](#cve-2026-77310) | `jackson-databind` 2.21.2 | medium 5.3 | false | none |
| [CVE-2026-45536](#cve-2026-45536) | `netty-transport-native-epoll` / `netty-transport-native-kqueue` 4.2.13.Final | medium 4.0 | false | none |
| [CVE-2026-106449](#cve-2026-106449) | `lz4-java` 1.11.0 | low 3.7 | false | none |

## Entries

### libxml2

- **Ids:** CVE-2026-6653, CVE-2026-74860, CVE-2026-86138, CVE-2026-86140, CVE-2026-86142, CVE-2026-86143, CVE-2026-86144
- **What:** Crafted XML can crash the reader or make it run foreign code. One of the ids concerns the Python part only, which is not there.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** PostgreSQL reads XML only when a query asks for it, and none of ours does. Whoever has a database password could send such a query.
- **What to do:** Debian has no fix yet. Fetch `postgres:18.6` again when it has been rebuilt.
- **Recorded:** 2026-12-26

### krb5, library

- **Ids:** CVE-2026-107364, CVE-2026-119079, CVE-2026-144713, CVE-2026-71199
- **What:** Crafted Kerberos data can be read past their end, keep the reader busy, or pass for another user's.
- **Where:** PostgreSQL image
- **Fixed in:** 3 of 4 in newer packages: CVE-2026-107364, CVE-2026-119079, CVE-2026-71199
- **Our assessment:** We use no Kerberos: the login is a password. PostgreSQL is linked with the library, though, and answers a request for Kerberos encryption before the login, so a program on this machine might reach it. Not tried.
- **What to do:** Fetch `postgres:18.6` again when it has been rebuilt with Debian's fix. CVE-2026-144713 has no fix yet.
- **Recorded:** 2026-12-26

### CVE-2026-89407

- **Also known as:** GHSA-p6pp-m3f8-5c89
- **What:** Checking whether a long text is a number takes time that grows with the square of its length.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-core-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.7
- **Our assessment:** Our tests read only JSON files of this repository. In the Spark image, Jackson reads Spark's own event logs and requests to its web interface, which only this machine can reach. Names and values of an uploaded file can appear inside those logs, but as texts, not where a number is expected. That last point is judged from how Spark works, not tried.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-50560

- **Also known as:** GHSA-563q-j3cm-6jxm
- **What:** A client can make a server start work and drop it again and again, which keeps it busy.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http2-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** As for CVE-2026-47244: it concerns the Spark Connect server, whose port is open to this machine only.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it. Look again when Spark Connect can be reached from other machines.
- **Recorded:** 2026-12-26

### CVE-2026-47244

- **Also known as:** GHSA-5x3r-wrvg-rp6q
- **What:** A server does not enforce its limit of requests at the same time on one connection.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http2-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** The Spark Connect server is built on these classes (looked up in its jar). Its port is open to this machine only, and whoever reaches it can run any query anyway, because it has no login. The app is only a client.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it. Look again when Spark Connect can be reached from other machines.
- **Recorded:** 2026-12-26

### CVE-2026-45674

- **Also known as:** GHSA-676x-f7gg-47vc
- **What:** A DNS server can give false addresses for names that are not its own (aliases).
- **Where:** Spark image (`netty-resolver-dns-4.2.13.Final.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** Netty's own name lookup has to be chosen by a program. gRPC and Spark ask Java for addresses, and here they look up only the names of our own containers. That they do so is known from their design, not tried.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-47691

- **Also known as:** GHSA-5pvg-856g-cp85
- **What:** A DNS server can give false addresses for names that are not its own (name servers).
- **Where:** Spark image (`netty-resolver-dns-4.2.13.Final.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** Netty's own name lookup has to be chosen by a program. gRPC and Spark ask Java for addresses, and here they look up only the names of our own containers. That they do so is known from their design, not tried.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### Go in gosu

- **Ids:** CVE-2025-61726, CVE-2025-61729, CVE-2025-68121, CVE-2026-111943, CVE-2026-25679, CVE-2026-27145, CVE-2026-32280, CVE-2026-32281, CVE-2026-32283, CVE-2026-33811, CVE-2026-33814, CVE-2026-33818, CVE-2026-39820, CVE-2026-39821, CVE-2026-39822, CVE-2026-39836, CVE-2026-42499, CVE-2026-42504, CVE-2026-56853, CVE-2026-56858, CVE-2026-56859, CVE-2026-56860, CVE-2026-56862, CVE-2026-78667, CVE-2026-78669, CVE-2026-97031, CVE-2026-97044, CVE-2026-97048, CVE-2026-97049, CVE-2026-97053
- **What:** Crafted network data, certificates, addresses or files can crash or deceive programs that are written in Go.
- **Where:** PostgreSQL image (`gosu`)
- **Fixed in:** all in newer packages
- **Our assessment:** `gosu` is a small program that starts PostgreSQL as its own user when the container starts, and then is gone. It opens no connection and reads no data from outside.
- **What to do:** Fetch `postgres:18.6` again when it has been rebuilt with a newer `gosu`.
- **Recorded:** 2026-12-26

### CVE-2022-46337

- **What:** A crafted user name gets past the login of a Derby database that checks users through LDAP.
- **Where:** Spark image (`derby-10.16.1.1.jar`)
- **Fixed in:** 10.16.1.2
- **Our assessment:** Derby comes with Spark for Hive's catalog. We run no Derby server and no LDAP; our data are in PostgreSQL.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-10050

- **What:** Two different passwords can count as the same in a login by HTTP Digest, when they hold letters outside Latin-1.
- **Where:** Spark image (`spark-core_2.13-4.3.0.jar`)
- **Fixed in:** 12.1.10
- **Our assessment:** Spark's web interface has no login here, so nothing checks passwords with Jetty. The app has a login of its own in Spring Security.
- **What to do:** Wait for a Spark release. Look again if Spark's web interface gets a login.
- **Recorded:** 2026-12-26

### CVE-2026-2332

- **What:** A crafted request is read as two, so a proxy in front can be deceived.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`)
- **Fixed in:** 9.4.60
- **Our assessment:** This Jetty is packed into Hadoop's library for servers of Hadoop, which we do not start. There is no proxy either. Spark's web interface uses another, newer Jetty.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-75595

- **Also known as:** GHSA-c4c3-7fpv-j4q5
- **What:** A server that picks its TLS settings by host name can be made to use the default ones, and so skip the check of client certificates.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-handler-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.17.Final
- **Our assessment:** Spark Connect and Spark's own connections run without TLS here, and the app opens no port with Netty. Its web server is Tomcat.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it. Look again when Spark Connect gets TLS.
- **Recorded:** 2026-12-26

### CVE-2026-84939

- **Also known as:** GHSA-27j2-h3m2-8237
- **What:** A crafted language setting makes FreeMarker load a template from another folder.
- **Where:** build (`build-logic`)
- **Fixed in:** 2.3.35
- **Our assessment:** FreeMarker comes with Kover and draws its coverage report while building. No one outside can choose the language there.
- **What to do:** Wait for a Kover release, or raise the library in `build-logic`.
- **Recorded:** 2026-12-26

### shadow

- **Ids:** CVE-2026-150246
- **What:** The tools for user accounts can be deceived about which system they change.
- **Where:** PostgreSQL image
- **Fixed in:** 1:4.17.5-0+deb13u1
- **Our assessment:** It takes another service that calls these tools for users; the container has none.
- **What to do:** Fetch `postgres:18.6` again when it has been rebuilt with Debian's fix.
- **Recorded:** 2026-12-26

### systemd

- **Ids:** CVE-2026-16742
- **What:** A local user of `systemd-homed` can add themselves to system groups.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** The program is not in the image, only two small libraries of systemd are (looked up).
- **What to do:** Nothing.
- **Recorded:** 2026-12-26

### CVE-2024-7254

- **Also known as:** GHSA-735f-pc8j-v9w8
- **What:** A deeply nested message ends in a stack overflow.
- **Where:** build (`spark-rules`)
- **Fixed in:** 3.25.5
- **Our assessment:** This old version belongs to the scalafix tool, which reads files that our own compiler has written. The app and Spark use newer ones.
- **What to do:** Goes with a newer scalafix.
- **Recorded:** 2026-12-26

### CVE-2026-43871

- **What:** A crafted Thrift message sends the reader into an endless loop.
- **Where:** Spark image (`libthrift-0.16.0.jar`)
- **Fixed in:** 0.24.0
- **Our assessment:** Spark has Thrift for Hive's catalog and for its JDBC server; we use and start neither.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-48586

- **What:** A small Thrift message unpacks to a huge one and uses up the memory.
- **Where:** Spark image (`libthrift-0.16.0.jar`)
- **Fixed in:** 0.24.0
- **Our assessment:** Spark has Thrift for Hive's catalog and for its JDBC server; we use and start neither.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-56745

- **Also known as:** GHSA-jppx-w49h-x2qq
- **What:** Cancelled SPDY requests leave memory behind.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** SPDY is an old protocol that nothing here speaks. Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-59901

- **Also known as:** GHSA-558v-64gr-wgg4
- **What:** A crafted bzip2 stream sends the reader into an endless loop.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-compression-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Nothing here unpacks bzip2 with Netty; no one sends any.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-68494

- **Also known as:** GHSA-r7wm-3cxj-wff9
- **What:** The parser for JSON that arrives in pieces lets through numbers that are longer than the limit.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-core-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.4
- **Our assessment:** Only the non-blocking parser is affected. Our tests read whole files, and none of Spark's own classes creates such a parser (searched in its jars).
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-93452

- **Also known as:** GHSA-pm27-vjq7-f5fv
- **What:** Compressing into a buffer that is too small writes past its end and can crash the Java process.
- **Where:** Spark image (`snappy-java-1.1.10.8.jar`); tests (`spark-rules`)
- **Fixed in:** 1.1.10.9
- **Our assessment:** Spark packs with LZ4 unless told otherwise, and we do not change that. Snappy would be used for Parquet files, which we neither read nor write.
- **What to do:** Wait for a Spark release. Look again if the engine ever writes Parquet or `spark.io.compression.codec` is set.
- **Recorded:** 2026-12-26

### sqlite

- **Ids:** CVE-2026-119373, CVE-2026-119374, CVE-2026-119379, CVE-2026-119586, CVE-2026-154739, CVE-2026-154740
- **What:** Crafted database files or queries can run foreign code.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** Another package of the image brings the library. PostgreSQL does not use it, and there are no SQLite files.
- **What to do:** Debian has no fix yet. Fetch `postgres:18.6` again when it has been rebuilt.
- **Recorded:** 2026-12-26

### gnupg

- **Ids:** CVE-2026-24882
- **What:** The helper for keys in a security chip can be made to run foreign code.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** The helper `tpm2daemon` is not in the image (looked up); Debian ships it as a package of its own.
- **What to do:** Nothing.
- **Recorded:** 2026-12-26

### zlib

- **Ids:** CVE-2026-85091
- **What:** Writing a compressed file after a failed write can go past the end of a buffer.
- **Where:** PostgreSQL image
- **Fixed in:** 1:1.3.dfsg+really1.3.1-1+deb13u1
- **Our assessment:** It concerns writing `.gz` files. The server writes none; we make no backups with it.
- **What to do:** Fetch `postgres:18.6` again when it has been rebuilt with Debian's fix.
- **Recorded:** 2026-12-26

### CVE-2026-102554

- **Also known as:** GHSA-xxph-c9ww-hj94
- **What:** A few bytes of a crafted serialized Java object reserve gigabytes of memory.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`guava-33.6.0-jre.jar`, `hadoop-client-runtime-3.5.0.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`, `spark-network-common_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 33.7.2-android
- **Our assessment:** The app takes no serialized Java objects from outside: uploads are CSV, and sessions stay in memory. Spark's processes send such objects to each other on ports that are not open outside the Docker network.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-142242

- **Also known as:** GHSA-j78m-9g88-c867
- **What:** A small encrypted token can unpack to hundreds of megabytes and use up the memory.
- **Where:** Spark image (`jjwt-impl-0.13.0.jar`); tests (`spark-rules`)
- **Fixed in:** no version yet
- **Our assessment:** Spark has the library for an optional login to its web interface by token (`spark.ui.filters`), which we do not switch on. The app does not have the library and accepts no tokens: a login is a session cookie.
- **What to do:** Nothing now, there is no fix. Look again if tokens are used for Spark's web interface.
- **Recorded:** 2026-12-26

### CVE-2026-24400

- **Also known as:** GHSA-rqfh-9r24-8c9r
- **What:** Comparing XML texts in a test can read files that the XML points to.
- **Where:** tests (`test-support`)
- **Fixed in:** 3.27.7
- **Our assessment:** The tests do not use the comparison (`isXmlEqualTo`), and they read no foreign XML.
- **What to do:** Raise AssertJ to 3.27.7 with the next update of the test libraries.
- **Recorded:** 2026-12-26

### CVE-2026-44249

- **Also known as:** GHSA-3qp7-7mw8-wx86
- **What:** Rules that allow or refuse IPv6 networks let the wrong addresses through.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-handler-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** Nothing here uses Netty's address rules; the ports are bound to this machine in `compose.yaml`.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-54512

- **Also known as:** GHSA-j3rv-43j4-c7qm
- **What:** A list of allowed classes is not checked for class names with type parameters, so JSON can create objects of other classes.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.4
- **Our assessment:** It takes a program that sets up such a list. None of Spark's own classes does (searched in its jars), and our tests read no class names from JSON. Spark's event logs do name a Java class in every entry, but only Spark writes them.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-54513

- **Also known as:** GHSA-rmj7-2vxq-3g9f
- **What:** A list of allowed classes lets through every array, whatever it holds.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.4
- **Our assessment:** It takes a program that sets up such a list. None of Spark's own classes does (searched in its jars), and our tests read no class names from JSON. Spark's event logs do name a Java class in every entry, but only Spark writes them.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### apt

- **Ids:** CVE-2026-109518
- **What:** Someone between the machine and the package server can slip in a foreign package.
- **Where:** Spark image
- **Fixed in:** 2.4.15ubuntu0.1
- **Our assessment:** Nothing is installed in the running container, and our `Dockerfile` installs no packages.
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
- **Recorded:** 2026-12-26

### util-linux

- **Ids:** CVE-2026-76642, CVE-2026-78408, CVE-2026-78409, CVE-2026-78410
- **What:** A local user can gain rights through `mount` and `nsenter`.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** It takes a user inside the container who may start programs. Only PostgreSQL runs there, and nobody logs in.
- **What to do:** Debian has no fix yet. Fetch `postgres:18.6` again when it has been rebuilt.
- **Recorded:** 2026-12-26

### glibc

- **Ids:** CVE-2026-136270, CVE-2026-146838
- **What:** Programs with raised rights trust a setting of the user who starts them; one old Hebrew character set can write past the end of a buffer.
- **Where:** PostgreSQL image; Spark image
- **Fixed in:** 1 of 2 in newer packages: CVE-2026-136270
- **Our assessment:** Nobody starts programs inside the containers, and the database uses UTF-8, not that character set.
- **What to do:** Fetch `postgres:18.6` again when it has been rebuilt with Debian's fix. Spark image: the same with `apache/spark`.
- **Recorded:** 2026-12-26

### ncurses

- **Ids:** CVE-2025-69720
- **What:** The tool `infocmp` can be crashed with a crafted terminal description.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** Nobody runs the tool in the container.
- **What to do:** Debian has no fix yet. Fetch `postgres:18.6` again when it has been rebuilt.
- **Recorded:** 2026-12-26

### CVE-2026-108106

- **Also known as:** GHSA-q233-g92q-qxp6
- **What:** A few crafted bytes reserve up to 2 GB of memory.
- **Where:** Spark image (`snappy-java-1.1.10.8.jar`); tests (`spark-rules`)
- **Fixed in:** 1.1.10.9
- **Our assessment:** Spark packs with LZ4 unless told otherwise, and we do not change that. Snappy would be used for Parquet files, which we neither read nor write.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-45416

- **Also known as:** GHSA-x4gw-5cx5-pgmh
- **What:** Nine bytes at the start of a TLS connection reserve 16 MB of memory.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-handler-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** Spark Connect and Spark's own connections run without TLS here, and the app opens no port with Netty.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it. Look again when Spark Connect gets TLS.
- **Recorded:** 2026-12-26

### CVE-2026-50010

- **Also known as:** GHSA-c653-97m9-rcg9
- **What:** With certain settings a TLS client no longer checks whether the certificate fits the server's name.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-handler-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** Spark Connect and Spark's own connections run without TLS here, and the app opens no port with Netty.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it. Look again when Spark Connect gets TLS: this one concerns the app as a client.
- **Recorded:** 2026-12-26

### CVE-2026-55831

- **Also known as:** GHSA-6jqx-86gh-f27w
- **What:** A SPDY peer can send settings without limit and use up the memory.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** SPDY is an old protocol that nothing here speaks. Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-55833

- **Also known as:** GHSA-mvh2-crg5-v77c
- **What:** Packed SPDY headers are unpacked on, past the size limit.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** SPDY is an old protocol that nothing here speaks. Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-56740

- **What:** A Telnet client can send variables without end and use up the memory.
- **Where:** app image (`jline-3.29.0-jdk8.jar`); Spark image (`hadoop-client-runtime-3.5.0.jar`, `jline-3.29.0-jdk8.jar`)
- **Fixed in:** 3.30.14
- **Our assessment:** JLine is the console of Spark's interactive shell. It comes with Spark's client; the app starts no shell and does not call it. No Telnet server runs.
- **What to do:** As for CVE-2026-77422.
- **Recorded:** 2026-12-26

### CVE-2026-56741

- **What:** A Telnet client can claim a huge window and use up the memory.
- **Where:** app image (`jline-3.29.0-jdk8.jar`); Spark image (`hadoop-client-runtime-3.5.0.jar`, `jline-3.29.0-jdk8.jar`)
- **Fixed in:** 3.30.14
- **Our assessment:** JLine is the console of Spark's interactive shell. It comes with Spark's client; the app starts no shell and does not call it. No Telnet server runs.
- **What to do:** As for CVE-2026-77422.
- **Recorded:** 2026-12-26

### CVE-2026-56819

- **Also known as:** GHSA-93wv-jw9v-4972
- **What:** Compressed HTTP/2 data for a request that is already closed leaves memory behind.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http2-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Spark Connect uses only the basic HTTP/2 classes; gRPC packs and unpacks its messages itself.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-68497

- **Also known as:** GHSA-q4xh-88c3-wmh7
- **What:** A date or duration with an endless number in it takes very long to read.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.6
- **Our assessment:** It takes a program that turns foreign JSON into objects with a field of this type. Our tests read only JSON files of this repository, and Spark reads only what it has written itself.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-77422

- **What:** A crafted search pattern makes the console's `grep` command hang.
- **Where:** app image (`jline-3.29.0-jdk8.jar`); Spark image (`hadoop-client-runtime-3.5.0.jar`, `jline-3.29.0-jdk8.jar`)
- **Fixed in:** 3.30.15
- **Our assessment:** JLine is the console of Spark's interactive shell. It comes with Spark's client; the app starts no shell and does not call it.
- **What to do:** Raise `org.jline:jline` in the app's build, or leave it out of the app; Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-77423

- **What:** A crafted search pattern makes the console's `less` command hang.
- **Where:** app image (`jline-3.29.0-jdk8.jar`); Spark image (`hadoop-client-runtime-3.5.0.jar`, `jline-3.29.0-jdk8.jar`)
- **Fixed in:** 3.30.15
- **Our assessment:** JLine is the console of Spark's interactive shell. It comes with Spark's client; the app starts no shell and does not call it.
- **What to do:** As for CVE-2026-77422.
- **Recorded:** 2026-12-26

### CVE-2026-89425

- **Also known as:** GHSA-7hhh-6rmp-j9qf
- **What:** A malformed word in JSON is copied into the error message in full, however long.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-core-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.7
- **Our assessment:** Only reading through Java's `DataInput` is affected. Our tests do not, and none of Spark's own classes does (searched in its jars).
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-91776

- **Also known as:** GHSA-wv8q-qhhj-9h54
- **What:** Every unknown type name in JSON stays in memory for good.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.7
- **Our assessment:** It takes classes with named types and a default for unknown ones. Spark's events are named by their class and have no default (looked up); our tests use neither.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-91777

- **Also known as:** GHSA-cxp5-3px4-pw24
- **What:** JSON with many references to objects that come later takes very long to read.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.7
- **Our assessment:** Our tests read only JSON files of this repository. None of Spark's own classes uses the feature (searched in its jars).
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-93451

- **Also known as:** GHSA-gwq9-9ffj-mvrv
- **What:** Unpacking into number arrays can write past their end.
- **Where:** Spark image (`snappy-java-1.1.10.8.jar`); tests (`spark-rules`)
- **Fixed in:** 1.1.10.9
- **Our assessment:** Spark packs with LZ4 unless told otherwise, and we do not change that. Snappy would be used for Parquet files, which we neither read nor write.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### Go in the buildpack's helper

- **Ids:** CVE-2026-97044, CVE-2026-97048, CVE-2026-97049, CVE-2026-97050, CVE-2026-97053
- **What:** Crafted host names, headers, uploads or JSON keep Go programs busy; an HTTPS proxy may see what a client sends.
- **Where:** app image (`ca-certificates` helper of the Paketo buildpack)
- **Fixed in:** all in newer packages
- **Our assessment:** The helper adds certificates that are given to the container before Java starts, and then is gone. We give none. That it opens no connection is known from its purpose, not looked up.
- **What to do:** Goes with a newer Paketo builder at one of the next `make image`.
- **Recorded:** 2026-12-26

### krb5, server programs

- **Ids:** CVE-2026-112315, CVE-2026-112316, CVE-2026-112317, CVE-2026-112318, CVE-2026-112319, CVE-2026-112320, CVE-2026-112321, CVE-2026-112322, CVE-2026-112323, CVE-2026-118380, CVE-2026-137717, CVE-2026-144715, CVE-2026-71200
- **What:** The servers of a Kerberos installation can be crashed or filled up.
- **Where:** PostgreSQL image
- **Fixed in:** 11 of 13 in newer packages: CVE-2026-112315, CVE-2026-112316, CVE-2026-112317, CVE-2026-112318, CVE-2026-112319, CVE-2026-112320, CVE-2026-112321, CVE-2026-112322, CVE-2026-112323, CVE-2026-118380, CVE-2026-71200
- **Our assessment:** The ids concern the programs `krb5kdc` and `kadmind`, which are not in the image (looked up).
- **What to do:** Nothing.
- **Recorded:** 2026-12-26

### openssl

- **Ids:** CVE-2026-107494, CVE-2026-124709
- **What:** A peer in a QUIC connection can use up the memory.
- **Where:** PostgreSQL image
- **Fixed in:** all in newer packages
- **Our assessment:** PostgreSQL does not speak QUIC, and TLS is off here.
- **What to do:** Fetch `postgres:18.6` again when it has been rebuilt with Debian's fix.
- **Recorded:** 2026-12-26

### perl

- **Ids:** CVE-2026-9538
- **What:** A crafted `.tar` file uses up the memory of a Perl program.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** PostgreSQL runs no Perl programs for us, and nobody sends such files.
- **What to do:** Debian has no fix yet. Fetch `postgres:18.6` again when it has been rebuilt.
- **Recorded:** 2026-12-26

### zstd

- **Ids:** CVE-2026-124851
- **What:** Crafted compressed data can show leftovers of memory.
- **Where:** PostgreSQL image
- **Fixed in:** 1.5.7+dfsg-1+deb13u1
- **Our assessment:** PostgreSQL would use it for backups and logs if told so. We do not, and nobody sends such data.
- **What to do:** Fetch `postgres:18.6` again when it has been rebuilt with Debian's fix.
- **Recorded:** 2026-12-26

### CVE-2026-106451

- **Also known as:** GHSA-mcr4-qmvw-px4g
- **What:** The library unpacks its native part into the shared folder for temporary files, where another user of the machine can replace it.
- **Where:** Spark image (`lz4-java-1.11.0.jar`); tests (`spark-rules`)
- **Fixed in:** 1.11.4
- **Our assessment:** In the containers only Spark's own user runs programs. On the Mac, each user has a folder for temporary files of their own.
- **What to do:** Wait for a Spark release. Look again if the tests run on a shared Linux machine.
- **Recorded:** 2026-12-26

### CVE-2026-43869

- **What:** A Thrift client does not check whether the server's certificate fits its name.
- **Where:** Spark image (`libthrift-0.16.0.jar`)
- **Fixed in:** 0.23.0
- **Our assessment:** Spark has Thrift for Hive's catalog and for its JDBC server; we use and start neither.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### acl

- **Ids:** CVE-2026-54369
- **What:** A local user can change the rights of foreign files through a link.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** It takes a user inside the container; nobody logs in there.
- **What to do:** Debian has no fix yet. Fetch `postgres:18.6` again when it has been rebuilt.
- **Recorded:** 2026-12-26

### dpkg

- **Ids:** CVE-2026-91094
- **What:** Unpacking a crafted source package changes files elsewhere.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** No packages are unpacked in the running container.
- **What to do:** Debian has no fix yet. Fetch `postgres:18.6` again when it has been rebuilt.
- **Recorded:** 2026-12-26

### ssl-cert-snakeoil.key

- **What:** A private key lies in the image, so everyone has it.
- **Where:** PostgreSQL image (`/etc/ssl/private/ssl-cert-snakeoil.key`)
- **Fixed in:** not planned; Debian puts this key for trials into the package `ssl-cert`
- **Our assessment:** TLS is off in our PostgreSQL, so nothing uses the key.
- **What to do:** Nothing. When PostgreSQL gets TLS, give it a key of its own.
- **Recorded:** 2026-12-26

### CVE-2026-34479

- **Also known as:** GHSA-h383-gmxw-35v2
- **What:** `Log4j1XmlLayout` writes log entries as broken XML when they hold certain characters, so other programs may lose them.
- **Where:** build (`spark-rules`)
- **Fixed in:** 2.25.4
- **Our assessment:** The scanner names the wrong library. The class belongs to `log4j-1.2-api`, which the compiler does not have; it is not in `log4j-core-2.17.1.jar` (looked up in the file).
- **What to do:** Nothing.
- **Recorded:** 2026-12-26

### CVE-2026-34480

- **Also known as:** GHSA-3pxv-7cmr-fjr4
- **What:** Log entries in XML become unreadable when they hold certain characters, so other programs may lose them.
- **Where:** build (`spark-rules`)
- **Fixed in:** 2.25.4
- **Our assessment:** This is the logging library of the Scala compiler and is used only while building. As far as we know, the compiler prints its log and neither sends it anywhere nor writes it as XML.
- **What to do:** Goes with a newer Scala compiler bridge.
- **Recorded:** 2026-12-26

### CVE-2026-59899

- **Also known as:** GHSA-q4f6-jm68-57ww
- **What:** Many requests sent in one go fill a queue without limit.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-59900

- **Also known as:** GHSA-c69g-56f8-xwqj
- **What:** When HTTP/2 is translated to HTTP/1, a second host name gets through and can deceive the next server.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http2-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Nothing here translates HTTP/2 to HTTP/1; Spark Connect speaks HTTP/2 only.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-75596

- **Also known as:** GHSA-fccg-mwvh-qqg4
- **What:** The start of a TLS connection sent in tiny pieces keeps the server busy.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-handler-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.17.Final
- **Our assessment:** Spark Connect and Spark's own connections run without TLS here, and the app opens no port with Netty.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it. Look again when Spark Connect gets TLS.
- **Recorded:** 2026-12-26

### CVE-2026-45673

- **Also known as:** GHSA-xmv7-r254-6q78
- **What:** The numbers of DNS questions can be guessed, so false answers can be slipped in.
- **Where:** Spark image (`netty-resolver-dns-4.2.13.Final.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** Netty's own name lookup has to be chosen by a program. gRPC and Spark ask Java for addresses, and here they look up only the names of our own containers. That they do so is known from their design, not tried.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-53914

- **Also known as:** GHSA-r937-wjx7-w2jp
- **What:** Whoever can write into the build cache can run code in the build.
- **Where:** build (`build-logic`)
- **Fixed in:** 2.4.20-Beta1
- **Our assessment:** The Gradle build cache is switched off, and the build runs only on the developer's machine. Whoever can write there can change the build itself.
- **What to do:** Goes with Kotlin 2.4.20, once Spring Boot supports it.
- **Recorded:** 2026-12-26

### CVE-2025-48924

- **Also known as:** GHSA-j288-q9x7-2f5v
- **What:** Looking up a class by a very long name ends in a stack overflow.
- **Where:** Spark image (`commons-lang-2.6.jar`); build (`build-logic`)
- **Fixed in:** 3.18.0
- **Our assessment:** Runs only inside Gradle while building, with class names from the build itself.
- **What to do:** Goes away with an update of the Gradle plugins that bring it.
- **Recorded:** 2026-12-26

### CVE-2026-54518

- **Also known as:** GHSA-rcqc-6cw3-h962
- **What:** Fields hidden by a view can be set through an unwrapped constructor parameter.
- **Where:** Spark image (`jackson-databind-2.21.2.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.4
- **Our assessment:** Our tests read only JSON files of this repository. None of Spark's own classes uses the feature (searched in its jars).
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-56746

- **Also known as:** GHSA-6cqp-g7gg-8hr5
- **What:** Requests from forbidden websites get through Netty's check of their origin.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own. The app checks requests in Spring Security.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-59888

- **Also known as:** GHSA-3pjw-73gf-8qr5
- **What:** An ignored field of a Java record is read after all when field names are translated.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.4
- **Our assessment:** Only Java records are affected. Our tests have none that they read from JSON, and Spark is written in Scala, with classes of another kind.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-59889

- **Also known as:** GHSA-5gvw-p9qm-jgwh
- **What:** Fields hidden by a view can be set through unwrapped properties.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.5
- **Our assessment:** Our tests read only JSON files of this repository. None of Spark's own classes uses the feature (searched in its jars).
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-59903

- **Also known as:** GHSA-8c42-7qj2-3j46
- **What:** A header that keeps answers for different websites apart is overwritten, so a cache may mix them up.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.17.Final
- **Our assessment:** Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-59949

- **Also known as:** GHSA-xx22-p4ch-683r
- **What:** Computing a checksum over a range outside the data crashes the Java process.
- **Where:** Spark image (`lz4-java-1.11.0.jar`); tests (`spark-rules`)
- **Fixed in:** 1.11.1
- **Our assessment:** It takes a caller that passes a wrong range. Only Spark calls it, on blocks that it has built itself.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### GHSA-mhm7-754m-9p8w

- **What:** Fields hidden by a view can be set through a constructor when the type is named outside the object.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.5
- **Our assessment:** Our tests read only JSON files of this repository. None of Spark's own classes uses the feature (searched in its jars).
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2025-68161

- **Also known as:** GHSA-vc5p-v9hr-52mj
- **What:** Logs sent over TLS go to a server whose name is not checked.
- **Where:** build (`spark-rules`)
- **Fixed in:** 2.25.3
- **Our assessment:** This is the logging library of the Scala compiler and is used only while building. As far as we know, the compiler prints its log and neither sends it anywhere nor writes it as XML.
- **What to do:** Goes with a newer Scala compiler bridge.
- **Recorded:** 2026-12-26

### CVE-2026-34477

- **Also known as:** GHSA-6hg6-v5c8-fphq
- **What:** The setting that checks the log server's name is ignored; the fix of CVE-2025-68161 was incomplete.
- **Where:** build (`spark-rules`)
- **Fixed in:** 2.25.4
- **Our assessment:** This is the logging library of the Scala compiler and is used only while building. As far as we know, the compiler prints its log and neither sends it anywhere nor writes it as XML.
- **What to do:** Goes with a newer Scala compiler bridge.
- **Recorded:** 2026-12-26

### CVE-2026-49844

- **Also known as:** GHSA-qv9r-c865-cp47
- **What:** Log entries with numbers such as NaN are written as invalid JSON.
- **Where:** Spark image (`log4j-api-2.25.4.jar`); tests (`spark-rules`); build (`spark-rules`)
- **Fixed in:** 2.25.5, 2.26.1
- **Our assessment:** Our Spark logs are plain text lines (`docker/spark/log4j2.properties`), not JSON. The app has 2.25.6, which is fixed.
- **What to do:** Compiler: goes with a newer Scala compiler bridge. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-59898

- **Also known as:** GHSA-4mp9-239f-g9hg
- **What:** A WebSocket can be opened with a request that a proxy does not recognise as one.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own. There are no WebSockets.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-116590

- **Also known as:** GHSA-xqrx-qh46-34m7
- **What:** Copying a range outside the data crashes the Java process.
- **Where:** Spark image (`snappy-java-1.1.10.8.jar`); tests (`spark-rules`)
- **Fixed in:** 1.1.10.9
- **Our assessment:** Spark packs with LZ4 unless told otherwise, and we do not change that. Snappy would be used for Parquet files, which we neither read nor write.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-59921

- **Also known as:** GHSA-gcjf-9mgh-3p7g
- **What:** A crafted file name can add headers to an upload that Netty sends.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own. Nothing sends files with it.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-83557

- **Also known as:** GHSA-gx83-3vf8-gh7j
- **What:** The built-in list of types that are too general to be safe lacks `Comparable`.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.6
- **Our assessment:** Only fields declared as `Comparable` are affected. Spark's event logs name their class within the narrower type `SparkListenerEvent`; our tests read no class names.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-106450

- **Also known as:** GHSA-gm45-99xc-r7wv
- **What:** Many tiny frames reserve megabytes each and keep the processor busy.
- **Where:** Spark image (`lz4-java-1.11.0.jar`); tests (`spark-rules`)
- **Fixed in:** 1.11.4
- **Our assessment:** Spark unpacks with LZ4 only what its own processes have packed a moment before (data moved between them, checkpoints). No user sends LZ4 data: uploads are CSV.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-106452

- **Also known as:** GHSA-4v53-57pg-c464
- **What:** A crafted header reserves up to 2 GB of memory.
- **Where:** Spark image (`lz4-java-1.11.0.jar`); tests (`spark-rules`)
- **Fixed in:** 1.11.2
- **Our assessment:** Spark unpacks with LZ4 only what its own processes have packed a moment before (data moved between them, checkpoints). No user sends LZ4 data: uploads are CSV.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-106453

- **Also known as:** GHSA-6cx8-rjf8-pr8g
- **What:** Five crafted bytes reserve 1 GB of memory.
- **Where:** Spark image (`lz4-java-1.11.0.jar`); tests (`spark-rules`)
- **Fixed in:** 1.11.2
- **Our assessment:** Spark unpacks with LZ4 only what its own processes have packed a moment before (data moved between them, checkpoints). No user sends LZ4 data: uploads are CSV.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-19032

- **Also known as:** GHSA-wjgm-6hv5-3cvf
- **What:** A file path in JSON can make Java ask installed file system extensions for it.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.6
- **Our assessment:** It takes a program that turns foreign JSON into objects with a field of this type. Our tests read only JSON files of this repository, and Spark reads only what it has written itself.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-48043

- **Also known as:** GHSA-c2gf-v879-257j
- **What:** Unpacking compressed HTTP/2 content leaves memory behind.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http2-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** Spark Connect uses only the basic HTTP/2 classes; gRPC packs and unpacks its messages itself.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-50020

- **Also known as:** GHSA-hvcg-qmg6-jm4c
- **What:** Control characters before a request are skipped, so a proxy may see other requests than the server.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-54514

- **Also known as:** GHSA-hgj6-7826-r7m5
- **What:** A network address in JSON is looked up at once, so a sender can make the server ask for any name.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.4
- **Our assessment:** It takes a program that turns foreign JSON into objects with a field of this type. Our tests read only JSON files of this repository, and Spark reads only what it has written itself.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-54515

- **Also known as:** GHSA-5jmj-h7xm-6q6v
- **What:** Ignored fields are read after all when their names differ in upper and lower case.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.5
- **Our assessment:** Our tests read only JSON files of this repository. None of Spark's own classes switches on reading without regard to upper and lower case (searched in its jars).
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-54516

- **Also known as:** GHSA-9fxm-vc8v-hj55
- **What:** A renamed field that should be ignored can still be set from JSON.
- **Where:** Spark image (`jackson-databind-2.21.2.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.4
- **Our assessment:** Our tests read only JSON files of this repository. Some of Spark's classes have ignored fields, but Spark reads them only from what it has written itself, and nothing secret is behind them.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-54517

- **Also known as:** GHSA-5hh8-q8hv-fr38
- **What:** Fields hidden by a view (`@JsonView`) can be set for lists and maps without a setter.
- **Where:** Spark image (`jackson-databind-2.21.2.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.4
- **Our assessment:** Our tests read only JSON files of this repository. None of Spark's own classes uses the feature (searched in its jars).
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-73508

- **Also known as:** GHSA-mfg7-5gfp-c4w3
- **What:** Malformed DNS answers leave memory behind.
- **Where:** Spark image (`netty-codec-dns-4.2.13.Final.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Netty's own name lookup has to be chosen by a program. gRPC and Spark ask Java for addresses, and here they look up only the names of our own containers. That they do so is known from their design, not tried.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-77310

- **Also known as:** GHSA-vvgp-rfg2-7rr6
- **What:** An internet address in JSON is looked up at once; the fix of CVE-2026-54514 missed this type.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`); tests (`spark-rules`, `test-support`)
- **Fixed in:** 2.21.5
- **Our assessment:** It takes a program that turns foreign JSON into objects with a field of this type. Our tests read only JSON files of this repository, and Spark reads only what it has written itself.
- **What to do:** Tests: raise `jackson` in `gradle/libs.versions.toml`. Spark image: wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-45536

- **Also known as:** GHSA-w573-9ffj-6ff9
- **What:** A program on the same machine can use up a process's open files through a local socket.
- **Where:** Spark image (`netty-transport-native-epoll-4.2.13.Final-linux-aarch_64.jar`, `netty-transport-native-epoll-4.2.13.Final-linux-riscv64.jar`, `netty-transport-native-epoll-4.2.13.Final-linux-x86_64.jar`, `netty-transport-native-kqueue-4.2.13.Final-osx-aarch_64.jar`, `netty-transport-native-kqueue-4.2.13.Final-osx-x86_64.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** It takes Netty's local sockets with passing of files, which Spark does not use as far as we know; its processes talk over TCP.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-106449

- **Also known as:** GHSA-343h-94h5-c4wr
- **What:** Many empty blocks in a row end in a stack overflow.
- **Where:** Spark image (`lz4-java-1.11.0.jar`); tests (`spark-rules`)
- **Fixed in:** 1.11.4
- **Our assessment:** Spark unpacks with LZ4 only what its own processes have packed a moment before (data moved between them, checkpoints). No user sends LZ4 data: uploads are CSV.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

## What the fields mean

- **Id:** the CVE number, or the GHSA number when there is none. `make audit` prints GHSA numbers and `make trivy` CVE numbers, so an entry names both, and a search for either finds it.
- **Scanner severity:** as published, with its CVSS score; the highest when the scanners differ or an entry has several ids.
- **Is false positive:** `true` only when the scanner is wrong and the vulnerable code is not there. A real vulnerability that cannot hurt us is `false`, with our severity `none`.
- **Our severity:** how bad it is for this application as it runs today, on one machine and open to that machine only:
  - `critical`: a stranger can read or change data, or run code
  - `high`: a signed-in user can reach another user's data, or a stranger can stop the app
  - `medium`: a signed-in user can stop or slow down the app for others
  - `low`: it takes an admin, a developer or another break-in first, or we could not rule it out
  - `none`: the vulnerable code is never used, or no one can reach it
- **Where:** `app image` (shipped with the app), `Spark image`, `PostgreSQL image`, `tests`, `build`.
- **Our assessment:** why our severity is what it is, and what was checked. What was not checked is said so.

## How to keep it

At the end of every phase, and after an update of a library or an image:

1. Run `make audit` and, with the images built, `make trivy`; write both down under Last scans.
2. Look up every reported id here. A new one gets a row and an entry, a known one an updated version and place.
3. A finding that is no longer reported is deleted, row and entry; the commit says what removed it, and git keeps the text.
4. Read our assessments again when what they rest on has changed: a new address the app listens on, a new Spark setting, a new way in for data.

Packages of the operating system and ready-made programs in images that we take as they are share one entry for each package, which lists all its ids. A package has two entries when some of its ids are false positives and others are not.

`make trivy` reports only High and Critical. Lower findings are here when `make audit` reports them, and otherwise not.
