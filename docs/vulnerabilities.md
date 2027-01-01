# Register of vulnerabilities

What the security scans report, and what it means for this application. The scanners know the libraries but not how we use them; that part is added here by hand, for every finding.

## Last scans

| Scan | Date | Commit | Result |
|---|---|---|---|
| `make audit` (OSV-Scanner 2.8.1, lockfiles) | 2027-01-01 | `974c188` | 49 findings: 46 in `spark-rules`, 2 in `build-logic`, 1 in `app`, none in `test-support` |
| `make trivy` (Trivy 0.77.0, repository and images, from Medium up) | 2027-01-01 | `974c188` | 11 in the lockfiles, 78 in `greedy-app:dev`, 651 in `greedy-spark:4.3.0`, 345 and one secret in `postgres:19.0`; a finding counts once for every file or package it is in |

Together 378 different vulnerabilities and one secret, in 116 entries. Which libraries of the operating system our processes really load was looked up in their memory on the same day.

## Findings

Sorted by our severity, then by the scanner's. Each id leads to its entry below.

| Id | Package | Scanner severity | False-positive | Our severity |
|---|---|---|---|---|
| [libxml2 (16)](#libxml2) | `libxml2` 2.9.13+dfsg-1ubuntu0.14 / 2.12.7+dfsg+really2.9.14-2.1+deb13u3 | critical 9.8 | no | low |
| [krb5, library (5)](#krb5-library) | `libkrb5-3` 1.19.2-2ubuntu0.10 / 1.21.3-5+deb13u2 | high 8.2 | no | low |
| [CVE-2026-89407](#cve-2026-89407) | `jackson-core` 2.21.2 | high 7.5 | no | low |
| [gcc (7)](#gcc) | `libstdc++6` 16-20260322-1ubuntu1.1 / 12.3.0-1ubuntu1~22.04.3 / 14.2.0-19 | medium 7.7 | no | low |
| [CVE-2026-50560](#cve-2026-50560) | `netty-codec-http2` 4.2.13.Final | medium 6.9 | no | low |
| [CVE-2026-47244](#cve-2026-47244) | `netty-codec-http2` 4.2.13.Final | medium 5.3 | no | low |
| [CVE-2026-45674](#cve-2026-45674) | `netty-resolver-dns` 4.2.13.Final | critical 10.0 | no | none |
| [CVE-2026-47691](#cve-2026-47691) | `netty-resolver-dns` 4.2.13.Final | critical 10.0 | no | none |
| [Go in gosu (62)](#go-in-gosu) | `stdlib` 1.24.6 | critical 10.0 | no | none |
| [CVE-2022-46337](#cve-2022-46337) | `derby` 10.16.1.1 | critical 9.8 | no | none |
| [CVE-2026-10050](#cve-2026-10050) | `jetty-security` 12.1.8 | critical 9.1 | no | none |
| [CVE-2026-2332](#cve-2026-2332) | `jetty-http` 9.4.58.v20250814 | critical 9.1 | no | none |
| [CVE-2026-75595](#cve-2026-75595) | `netty-handler` 4.2.13.Final | critical 9.1 | no | none |
| [CVE-2026-84939](#cve-2026-84939) | `freemarker` 2.3.32 | critical 9.1 | no | none |
| [systemd (2)](#systemd) | `libsystemd0` 257.13-1~deb13u1 | high 8.8 | yes | none |
| [CVE-2024-7254](#cve-2024-7254) | `protobuf-java` 3.19.6 | high 8.7 | no | none |
| [CVE-2026-43871](#cve-2026-43871) | `libthrift` 0.16.0 | high 8.7 | no | none |
| [CVE-2026-48586](#cve-2026-48586) | `libthrift` 0.16.0 | high 8.7 | no | none |
| [CVE-2026-56745](#cve-2026-56745) | `netty-codec-http` 4.2.13.Final | high 8.7 | no | none |
| [CVE-2026-59901](#cve-2026-59901) | `netty-codec-compression` 4.2.13.Final | high 8.7 | no | none |
| [CVE-2026-68494](#cve-2026-68494) | `jackson-core` 2.21.2 | high 8.7 | no | none |
| [CVE-2026-93452](#cve-2026-93452) | `snappy-java` 1.1.10.8 | high 8.7 | no | none |
| [sqlite (44)](#sqlite) | `libsqlite3-0` 3.37.2-2ubuntu0.8 / 3.46.1-7+deb13u2 | high 8.5 | no | none |
| [gnupg](#gnupg) | `gnupg` 2.4.7-21+deb13u1 | high 8.4 | yes | none |
| [CVE-2026-102554](#cve-2026-102554) | `guava` 32.0.0-jre | high 8.2 | no | none |
| [CVE-2026-142242](#cve-2026-142242) | `jjwt-impl` 0.13.0 | high 8.2 | no | none |
| [apt](#apt) | `apt` 2.4.14 | high 8.1 | no | none |
| [CVE-2026-44249](#cve-2026-44249) | `netty-handler` 4.2.13.Final | high 8.1 | no | none |
| [CVE-2026-54512](#cve-2026-54512) | `jackson-databind` 2.21.2 | high 8.1 | no | none |
| [CVE-2026-54513](#cve-2026-54513) | `jackson-databind` 2.21.2 | high 8.1 | no | none |
| [util-linux (5)](#util-linux) | `util-linux` 2.41.5-0+deb13u1 | high 7.9 | no | none |
| [glibc (17)](#glibc) | `libc6` 2.43-2ubuntu2.9 / 2.35-0ubuntu3.15 / 2.41-12+deb13u6 | high 7.8 | no | none |
| [ncurses](#ncurses) | `ncurses-bin` 6.5+20250216-2 | high 7.8 | no | none |
| [CVE-2026-108106](#cve-2026-108106) | `snappy-java` 1.1.10.8 | high 7.5 | no | none |
| [CVE-2026-45416](#cve-2026-45416) | `netty-handler` 4.2.13.Final | high 7.5 | no | none |
| [CVE-2026-50010](#cve-2026-50010) | `netty-handler` 4.2.13.Final | high 7.5 | no | none |
| [CVE-2026-55831](#cve-2026-55831) | `netty-codec-http` 4.2.13.Final | high 7.5 | no | none |
| [CVE-2026-55833](#cve-2026-55833) | `netty-codec-http` 4.2.13.Final | high 7.5 | no | none |
| [CVE-2026-56740](#cve-2026-56740) | `jline-remote-telnet` 3.29.0 | high 7.5 | no | none |
| [CVE-2026-56741](#cve-2026-56741) | `jline-remote-telnet` 3.29.0 | high 7.5 | no | none |
| [CVE-2026-56819](#cve-2026-56819) | `netty-codec-http2` 4.2.13.Final | high 7.5 | no | none |
| [CVE-2026-68497](#cve-2026-68497) | `jackson-databind` 2.21.2 | high 7.5 | no | none |
| [CVE-2026-77422](#cve-2026-77422) | `jline-builtins` 3.29.0 | high 7.5 | no | none |
| [CVE-2026-77423](#cve-2026-77423) | `jline-builtins` 3.29.0 | high 7.5 | no | none |
| [CVE-2026-89425](#cve-2026-89425) | `jackson-core` 2.21.2 | high 7.5 | no | none |
| [CVE-2026-91776](#cve-2026-91776) | `jackson-databind` 2.21.2 | high 7.5 | no | none |
| [CVE-2026-91777](#cve-2026-91777) | `jackson-databind` 2.21.2 | high 7.5 | no | none |
| [CVE-2026-93451](#cve-2026-93451) | `snappy-java` 1.1.10.8 | high 7.5 | no | none |
| [Go in the buildpack's helper (6)](#go-in-the-buildpacks-helper) | `stdlib` 1.27.4 | high 7.5 | no | none |
| [krb5, server programs (21)](#krb5-server-programs) | `libkrb5-3` 1.19.2-2ubuntu0.10 / 1.21.3-5+deb13u2 | high 7.5 | yes | none |
| [perl (14)](#perl) | `perl` 5.34.0-3ubuntu1.9 / 5.40.1-6+deb13u1 | high 7.5 | no | none |
| [CVE-2026-106451](#cve-2026-106451) | `lz4-java` 1.11.0 | high 7.3 | no | none |
| [CVE-2026-43869](#cve-2026-43869) | `libthrift` 0.16.0 | high 7.3 | no | none |
| [acl (2)](#acl) | `libacl1` 2.3.2-2+b1 | high 7.1 | no | none |
| [dpkg](#dpkg) | `dpkg` 1.21.1ubuntu2.6 / 1.22.22 | high 7.1 | no | none |
| [ssl-cert-snakeoil.key](#ssl-cert-snakeoilkey) | `ssl-cert` | secret, no score | no | none |
| [expat (15)](#expat) | `libexpat1` 2.4.7-1ubuntu0.9 | medium 8.7 | no | none |
| [pcre2 (7)](#pcre2) | `libpcre2-8-0` 10.39-3ubuntu0.1 | medium 8.2 | no | none |
| [libtirpc (4)](#libtirpc) | `libtirpc3` 1.3.2-2ubuntu0.1 | medium 8.1 | no | none |
| [binutils (22)](#binutils) | `binutils` 2.38-4ubuntu2.12 | medium 7.8 | no | none |
| [openssl (14)](#openssl) | `openssl` 3.5.5-1ubuntu3.8 / 3.0.2-0ubuntu1.30 / 3.5.10-1~deb13u1 | medium 7.7 | no | none |
| [CVE-2026-10051](#cve-2026-10051) | `jetty-server` 12.1.8 | medium 7.5 | no | none |
| [CVE-2026-45205](#cve-2026-45205) | `commons-configuration2` 2.10.1 | medium 7.5 | no | none |
| [cyrus-sasl (2)](#cyrus-sasl) | `libsasl2-2` 2.1.27+dfsg2-3ubuntu1.2 / 2.1.28+dfsg1-9 | medium 7.5 | no | none |
| [CVE-2026-18401](#cve-2026-18401) | `jackson-core` 2.19.2 | medium 6.9 | no | none |
| [CVE-2026-34479](#cve-2026-34479) | `log4j-core` 2.17.1 | medium 6.9 | yes | none |
| [CVE-2026-34480](#cve-2026-34480) | `log4j-core` 2.17.1 | medium 6.9 | no | none |
| [CVE-2026-59899](#cve-2026-59899) | `netty-codec-http` 4.2.13.Final | medium 6.9 | no | none |
| [CVE-2026-59900](#cve-2026-59900) | `netty-codec-http2` 4.2.13.Final | medium 6.9 | no | none |
| [CVE-2026-6860](#cve-2026-6860) | `vertx-core` 4.5.26 | medium 6.9 | no | none |
| [CVE-2026-75596](#cve-2026-75596) | `netty-handler` 4.2.13.Final | medium 6.9 | no | none |
| [CVE-2026-45673](#cve-2026-45673) | `netty-resolver-dns` 4.2.13.Final | medium 6.8 | no | none |
| [lmdb](#lmdb) | `liblmdb0` 0.9.24-1build2 | medium 6.8 | no | none |
| [curl (2)](#curl) | `curl` 7.81.0-1ubuntu1.30 | medium 6.5 | no | none |
| [CVE-2025-48924](#cve-2025-48924) | `commons-lang3` 3.16.0 | medium 6.5 | no | none |
| [CVE-2026-56746](#cve-2026-56746) | `netty-codec-http` 4.2.13.Final | medium 6.5 | no | none |
| [CVE-2026-57914](#cve-2026-57914) | `kerby-asn1` 2.0.3 | medium 6.5 | no | none |
| [CVE-2026-59903](#cve-2026-59903) | `netty-codec-http` 4.2.13.Final | medium 6.5 | no | none |
| [CVE-2026-59949](#cve-2026-59949) | `lz4-java` 1.11.0 | medium 6.5 | no | none |
| [CVE-2026-77421](#cve-2026-77421) | `jline-builtins` 3.29.0 / 3.9.0 | medium 6.5 | no | none |
| [jackson-databind: what JSON may set (7)](#jackson-databind-what-json-may-set) | `jackson-databind` 2.18.6 / 2.19.2 / 2.21.2 | medium 6.5 | no | none |
| [wget](#wget) | `wget` 1.21.2-2ubuntu1.5 | medium 6.5 | no | none |
| [attr](#attr) | `libattr1` 1:2.5.2-3 | medium 6.3 | no | none |
| [CVE-2024-6763](#cve-2024-6763) | `jetty-http` 9.4.58.v20250814 | medium 6.3 | no | none |
| [CVE-2025-68161](#cve-2025-68161) | `log4j-core` 2.17.1 | medium 6.3 | no | none |
| [CVE-2026-34477](#cve-2026-34477) | `log4j-core` 2.17.1 | medium 6.3 | no | none |
| [CVE-2026-49844](#cve-2026-49844) | `log4j-api` 2.17.1, 2.25.4 | medium 6.3 | no | none |
| [CVE-2026-59898](#cve-2026-59898) | `netty-codec-http` 4.2.13.Final | medium 6.3 | no | none |
| [p11-kit (2)](#p11-kit) | `libp11-kit0` 0.25.5-3 | medium 6.2 | no | none |
| [CVE-2026-116590](#cve-2026-116590) | `snappy-java` 1.1.10.8 | medium 5.9 | no | none |
| [gnupg, signatures](#gnupg-signatures) | `gnupg` 2.4.7-21+deb13u1 | medium 5.9 | no | none |
| [CVE-2026-59921](#cve-2026-59921) | `netty-codec-http` 4.2.13.Final | medium 5.7 | no | none |
| [CVE-2026-83557](#cve-2026-83557) | `jackson-databind` 2.18.6 / 2.19.2 / 2.21.2 | medium 5.6 | no | none |
| [CVE-2024-29869](#cve-2024-29869) | `hive-exec` 2.3.10 | medium 5.5 | no | none |
| [CVE-2026-77420](#cve-2026-77420) | `jline-reader` 3.29.0 / 3.9.0 | medium 5.5 | no | none |
| [dash (2)](#dash) | `dash` 0.5.11+git20210903+057cd650a4ed-3build1 | medium 5.5 | no | none |
| [libxslt](#libxslt) | `libxslt1.1` 1.1.35-1.2+deb13u3 | medium 5.5 | no | none |
| [tar (3)](#tar) | `tar` 1.34+dfsg-1ubuntu0.1.22.04.6 / 1.35+dfsg-3.1 | medium 5.5 | no | none |
| [CVE-2026-26032](#cve-2026-26032) | `ivy` 2.5.3 | medium 5.4 | no | none |
| [CVE-2026-106450](#cve-2026-106450) | `lz4-java` 1.11.0 | medium 5.3 | no | none |
| [CVE-2026-106452](#cve-2026-106452) | `lz4-java` 1.11.0 | medium 5.3 | no | none |
| [CVE-2026-106453](#cve-2026-106453) | `lz4-java` 1.11.0 | medium 5.3 | no | none |
| [CVE-2026-48043](#cve-2026-48043) | `netty-codec-http2` 4.2.13.Final | medium 5.3 | no | none |
| [CVE-2026-50020](#cve-2026-50020) | `netty-codec-http` 4.2.13.Final | medium 5.3 | no | none |
| [CVE-2026-6790](#cve-2026-6790) | `jetty-server` 12.1.8 | medium 5.3 | no | none |
| [CVE-2026-73508](#cve-2026-73508) | `netty-codec-dns` 4.2.13.Final | medium 5.3 | no | none |
| [CVE-2026-8384](#cve-2026-8384) | `jetty-util` 12.1.8 | medium 5.3 | no | none |
| [jackson-databind: names that are looked up (3)](#jackson-databind-names-that-are-looked-up) | `jackson-databind` 2.18.6 / 2.19.2 / 2.21.2 | medium 5.3 | no | none |
| [bzip2](#bzip2) | `libbz2-1.0` 1.0.8-6 | medium 5.0 | no | none |
| [linux-pam](#linux-pam) | `libpam0g` 1.7.0-5 | medium 4.8 | no | none |
| [CVE-2026-45536](#cve-2026-45536) | `netty-transport-native-epoll` / `netty-transport-native-kqueue` 4.2.13.Final | medium 4.0 | no | none |
| [gnutls (8)](#gnutls) | `libgnutls30` 3.7.3-4ubuntu1.9 / 3.8.9-3+deb13u4 | medium, no score | no | none |
| [icu](#icu) | `libicu76` 70.1-2 / 76.1-4 | medium, no score | no | none |
| [less](#less) | `less` 668-1 | medium, no score | no | none |
| [rtmpdump (2)](#rtmpdump) | `librtmp1` 2.4+20151223.gitfa8646d.1-2build4 | medium, no score | no | none |
| [CVE-2026-106449](#cve-2026-106449) | `lz4-java` 1.11.0 | low 3.7 | no | none |

## Entries

### libxml2

- **Ids:** CVE-2026-137067, CVE-2026-137068, CVE-2026-137069, CVE-2026-137072, CVE-2026-137073, CVE-2026-137074, CVE-2026-137075, CVE-2026-137082, CVE-2026-6653, CVE-2026-74860, CVE-2026-76781, CVE-2026-86138, CVE-2026-86140, CVE-2026-86142, CVE-2026-86143, CVE-2026-86144
- **What:** Crafted XML can crash the reader or make it run foreign code. One of the ids concerns the Python part only, which is not there.
- **Where:** Spark image; PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** PostgreSQL reads XML only when a query asks for it, and none of ours does. Whoever has a database password could send such a query. In the Spark image only tools for DNS bring the library, and Java does not load it.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`.
- **Recorded:** 2026-12-26, more ids 2027-01-01

### krb5, library

- **Ids:** CVE-2026-107778, CVE-2026-112314, CVE-2026-118380, CVE-2026-144713, CVE-2026-71199
- **What:** Crafted Kerberos data can be read past their end, keep the reader busy, crash a service that accepts them, or pass for another user's.
- **Where:** Spark image; PostgreSQL image
- **Fixed in:** Spark image: all in newer packages; PostgreSQL image: no version yet
- **Our assessment:** We use no Kerberos: the login is a password. PostgreSQL is linked with the library, though, and answers a request for Kerberos encryption before the login, so a program on this machine might reach it. Not tried. In the Spark image nothing uses it: Java has its own Kerberos, which is not turned on.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`.
- **Recorded:** 2026-12-26, more ids 2027-01-01

### CVE-2026-89407

- **What:** Checking whether a long text is a number takes time that grows with the square of its length.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-core-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** 2.21.7
- **Our assessment:** In the Spark image, Jackson reads Spark's own event logs and requests to its web interface, which only this machine can reach. Names and values of an uploaded file can appear inside those logs, but as texts, not where a number is expected. That last point is judged from how Spark works, not tried.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### gcc

- **Ids:** CVE-2026-102010, CVE-2026-114690, CVE-2026-114691, CVE-2026-115455, CVE-2026-115456, CVE-2026-125709, CVE-2026-95619
- **What:** Some functions of the C++ library write past the end of a buffer when they get extremely large or crafted input.
- **Where:** app image; Spark image; PostgreSQL image
- **Fixed in:** app image: no version yet; Spark image: all in newer packages; PostgreSQL image: no version yet
- **Our assessment:** Java brings its own copy of the library (none of the JDK's files is linked with this one). In the PostgreSQL image, ICU and the compiler for queries are. The functions are rare ones: a parallel search, a set of bits read from wide characters, arrays larger than any memory. Whether ICU or the compiler call one was not looked up.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`. App image: a newer Paketo builder.
- **Recorded:** 2027-01-01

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

- **Ids:** CVE-2025-47912, CVE-2025-58183, CVE-2025-58185, CVE-2025-58187, CVE-2025-58188, CVE-2025-58189, CVE-2025-61723, CVE-2025-61724, CVE-2025-61725, CVE-2025-61726, CVE-2025-61727, CVE-2025-61728, CVE-2025-61729, CVE-2025-61730, CVE-2025-68121, CVE-2026-111943, CVE-2026-25679, CVE-2026-27142, CVE-2026-27145, CVE-2026-32280, CVE-2026-32281, CVE-2026-32282, CVE-2026-32283, CVE-2026-32288, CVE-2026-32289, CVE-2026-33811, CVE-2026-33814, CVE-2026-33818, CVE-2026-39820, CVE-2026-39821, CVE-2026-39822, CVE-2026-39823, CVE-2026-39825, CVE-2026-39826, CVE-2026-39836, CVE-2026-42499, CVE-2026-42504, CVE-2026-42505, CVE-2026-42507, CVE-2026-56853, CVE-2026-56858, CVE-2026-56859, CVE-2026-56860, CVE-2026-56862, CVE-2026-56866, CVE-2026-78659, CVE-2026-78660, CVE-2026-78663, CVE-2026-78667, CVE-2026-78669, CVE-2026-94439, CVE-2026-94440, CVE-2026-94448, CVE-2026-97030, CVE-2026-97031, CVE-2026-97032, CVE-2026-97044, CVE-2026-97047, CVE-2026-97048, CVE-2026-97049, CVE-2026-97053, CVE-2026-97054
- **What:** Crafted network data, certificates, addresses or files can crash or deceive programs that are written in Go.
- **Where:** PostgreSQL image (`gosu`)
- **Fixed in:** all in newer packages
- **Our assessment:** `gosu` is a small program that starts PostgreSQL as its own user when the container starts, and then is gone. It opens no connection and reads no data from outside.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a newer `gosu`.
- **Recorded:** 2026-12-26, more ids 2027-01-01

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

### systemd

- **Ids:** CVE-2026-15059, CVE-2026-16742
- **What:** A local user can add themselves to system groups through `systemd-homed`, or end foreign programs through `systemd-oomd`.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** Neither program is in the image (looked up), and systemd does not run in a container.
- **What to do:** Nothing.
- **Recorded:** 2026-12-26, more ids 2027-01-01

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

- **What:** The parser for JSON that arrives in pieces lets through numbers that are longer than the limit.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-core-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** 2.21.4
- **Our assessment:** Only the non-blocking parser is affected. None of Spark's own classes creates such a parser (searched in its jars).
- **What to do:** Wait for a Spark release.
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

- **Ids:** CVE-2026-119371, CVE-2026-119372, CVE-2026-119373, CVE-2026-119374, CVE-2026-119375, CVE-2026-119376, CVE-2026-119378, CVE-2026-119379, CVE-2026-119586, CVE-2026-119591, CVE-2026-145576, CVE-2026-145577, CVE-2026-152923, CVE-2026-154739, CVE-2026-154740, CVE-2026-154741, CVE-2026-154742, CVE-2026-156327, CVE-2026-156328, CVE-2026-156329, CVE-2026-156330, CVE-2026-156331, CVE-2026-156332, CVE-2026-156333, CVE-2026-156334, CVE-2026-156335, CVE-2026-159445, CVE-2026-159446, CVE-2026-159447, CVE-2026-159448, CVE-2026-159449, CVE-2026-159450, CVE-2026-159451, CVE-2026-159452, CVE-2026-159453, CVE-2026-159454, CVE-2026-159455, CVE-2026-159456, CVE-2026-159457, CVE-2026-159458, CVE-2026-159459, CVE-2026-159460, CVE-2026-50812, CVE-2026-50813
- **What:** Crafted database files or queries can crash a program, show its memory or run foreign code.
- **Where:** Spark image; PostgreSQL image
- **Fixed in:** Spark image: 10 of 12 in newer packages; PostgreSQL image: no version yet
- **Our assessment:** Other packages of the images bring the library (`gpg`, and in the Spark image `libnss3`). Neither PostgreSQL nor Java uses it, and there are no SQLite files.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`.
- **Recorded:** 2026-12-26, more ids 2027-01-01

### gnupg

- **Ids:** CVE-2026-24882
- **What:** The helper for keys in a security chip can be made to run foreign code.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** The helper `tpm2daemon` is not in the image (looked up); Debian ships it as a package of its own.
- **What to do:** Nothing.
- **Recorded:** 2026-12-26

### CVE-2026-102554

- **Also known as:** GHSA-xxph-c9ww-hj94
- **What:** A few bytes of a crafted serialized Java object reserve gigabytes of memory.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`guava-33.6.0-jre.jar`, `hadoop-client-runtime-3.5.0.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`, `spark-network-common_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 33.7.2-android
- **Our assessment:** The app takes no serialized Java objects from outside: uploads are text, CSV or `.tab`, and sessions stay in memory. Spark's processes send such objects to each other on ports that are not open outside the Docker network.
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

### apt

- **Ids:** CVE-2026-109518
- **What:** Someone between the machine and the package server can slip in a foreign package.
- **Where:** Spark image
- **Fixed in:** 2.4.15ubuntu0.1
- **Our assessment:** Nothing is installed in the running container, and our `Dockerfile` installs no packages.
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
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

- **What:** A list of allowed classes is not checked for class names with type parameters, so JSON can create objects of other classes.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** 2.21.4
- **Our assessment:** It takes a program that sets up such a list. None of Spark's own classes does (searched in its jars). Spark's event logs do name a Java class in every entry, but only Spark writes them.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-54513

- **What:** A list of allowed classes lets through every array, whatever it holds.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** 2.21.4
- **Our assessment:** It takes a program that sets up such a list. None of Spark's own classes does (searched in its jars). Spark's event logs do name a Java class in every entry, but only Spark writes them.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### util-linux

- **Ids:** CVE-2026-3184, CVE-2026-76642, CVE-2026-78408, CVE-2026-78409, CVE-2026-78410
- **What:** A local user can gain rights through `mount` and `nsenter`; a crafted host name can deceive the rules of `login`.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** It takes a user inside the container who may start programs, or a login over the network. Only PostgreSQL runs in the container, and nobody logs in there.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix.
- **Recorded:** 2026-12-26, more ids 2027-01-01

### glibc

- **Ids:** CVE-2026-100290, CVE-2026-115819, CVE-2026-121757, CVE-2026-121758, CVE-2026-124024, CVE-2026-126765, CVE-2026-136270, CVE-2026-145112, CVE-2026-146837, CVE-2026-146838, CVE-2026-148716, CVE-2026-18374, CVE-2026-84243, CVE-2026-8674, CVE-2026-86805, CVE-2026-95818, CVE-2026-97399
- **What:** Programs with raised rights trust settings of the user who starts them; some old character sets, regular expressions, wide-character input and crafted answers of a DNS server can crash a program or write past the end of a buffer.
- **Where:** app image; Spark image; PostgreSQL image
- **Fixed in:** app image: no version yet; Spark image: 15 of 17 in newer packages; PostgreSQL image: no version yet
- **Our assessment:** Nobody starts programs inside the containers. The database uses UTF-8 and none of those character sets, and PostgreSQL and Java have regular expressions of their own. The names that the containers look up are those of each other, which Docker answers.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`. App image: a newer Paketo builder.
- **Recorded:** 2026-12-26, more ids 2027-01-01

### ncurses

- **Ids:** CVE-2025-69720
- **What:** The tool `infocmp` can be crashed with a crafted terminal description.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** Nobody runs the tool in the container.
- **What to do:** Debian has no fix yet. Fetch `postgres:19.0` again when it has been rebuilt.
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
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jline-3.29.0-jdk8.jar`)
- **Fixed in:** 3.30.14
- **Our assessment:** JLine is the console of Spark's interactive shell. We start no shell. No Telnet server runs.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-56741

- **What:** A Telnet client can claim a huge window and use up the memory.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jline-3.29.0-jdk8.jar`)
- **Fixed in:** 3.30.14
- **Our assessment:** JLine is the console of Spark's interactive shell. We start no shell. No Telnet server runs.
- **What to do:** Wait for a Spark release.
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

- **What:** A date or duration with an endless number in it takes very long to read.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** 2.21.6
- **Our assessment:** It takes a program that turns foreign JSON into objects with a field of this type. Spark reads only what it has written itself.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-77422

- **What:** A crafted search pattern makes the console's `grep` command hang.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jline-3.29.0-jdk8.jar`)
- **Fixed in:** 3.30.15
- **Our assessment:** JLine is the console of Spark's interactive shell. We start no shell.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-77423

- **What:** A crafted search pattern makes the console's `less` command hang.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jline-3.29.0-jdk8.jar`)
- **Fixed in:** 3.30.15
- **Our assessment:** JLine is the console of Spark's interactive shell. We start no shell.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-89425

- **What:** A malformed word in JSON is copied into the error message in full, however long.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-core-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** 2.21.7
- **Our assessment:** Only reading through Java's `DataInput` is affected. None of Spark's own classes does (searched in its jars).
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-91776

- **What:** Every unknown type name in JSON stays in memory for good.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** 2.21.7
- **Our assessment:** It takes classes with named types and a default for unknown ones. Spark's events are named by their class and have no default (looked up).
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-91777

- **What:** JSON with many references to objects that come later takes very long to read.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** 2.21.7
- **Our assessment:** None of Spark's own classes uses the feature (searched in its jars).
- **What to do:** Wait for a Spark release.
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

- **Ids:** CVE-2026-97044, CVE-2026-97047, CVE-2026-97048, CVE-2026-97049, CVE-2026-97050, CVE-2026-97053
- **What:** Crafted host names, headers, uploads or JSON keep Go programs busy; an HTTPS proxy may see what a client sends.
- **Where:** app image (`ca-certificates` helper of the Paketo buildpack)
- **Fixed in:** all in newer packages
- **Our assessment:** The helper adds certificates that are given to the container before Java starts, and then is gone. We give none. That it opens no connection is known from its purpose, not looked up.
- **What to do:** Goes with a newer Paketo builder at one of the next `make image`.
- **Recorded:** 2026-12-26, more ids 2027-01-01

### krb5, server programs

- **Ids:** CVE-2026-107364, CVE-2026-107708, CVE-2026-107884, CVE-2026-112315, CVE-2026-112316, CVE-2026-112317, CVE-2026-112318, CVE-2026-112319, CVE-2026-112320, CVE-2026-112321, CVE-2026-112322, CVE-2026-112323, CVE-2026-119079, CVE-2026-131917, CVE-2026-131918, CVE-2026-137717, CVE-2026-138338, CVE-2026-144714, CVE-2026-144715, CVE-2026-144716, CVE-2026-71200
- **What:** The servers of a Kerberos installation can be crashed, filled up or deceived.
- **Where:** Spark image; PostgreSQL image
- **Fixed in:** Spark image: 18 of 19 in newer packages; PostgreSQL image: no version yet
- **Our assessment:** The ids concern the programs `krb5kdc` and `kadmind`, which are in neither image (looked up).
- **What to do:** Nothing.
- **Recorded:** 2026-12-26, more ids 2027-01-01

### perl

- **Ids:** CVE-2026-139841, CVE-2026-139842, CVE-2026-139843, CVE-2026-139845, CVE-2026-148636, CVE-2026-151128, CVE-2026-151129, CVE-2026-15534, CVE-2026-40558, CVE-2026-48959, CVE-2026-48962, CVE-2026-7017, CVE-2026-82560, CVE-2026-9538
- **What:** Crafted archives, patterns, file names or web addresses make a Perl program use up memory, write to other places or run foreign code.
- **Where:** Spark image; PostgreSQL image
- **Fixed in:** Spark image: all in newer packages; PostgreSQL image: no version yet
- **Our assessment:** PostgreSQL and Spark run no Perl programs for us, and nobody sends such data to one.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`.
- **Recorded:** 2026-12-26, more ids 2027-01-01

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

- **Ids:** CVE-2026-54369, CVE-2026-54370
- **What:** A local user can change the rights of foreign files through a link.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** It takes a user inside the container; nobody logs in there.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix.
- **Recorded:** 2026-12-26, more ids 2027-01-01

### dpkg

- **Ids:** CVE-2026-91094
- **What:** Unpacking a crafted source package changes files elsewhere.
- **Where:** Spark image; PostgreSQL image
- **Fixed in:** Spark image: 1.21.1ubuntu2.7; PostgreSQL image: no version yet
- **Our assessment:** No packages are unpacked in the running container.
- **What to do:** Debian has no fix yet. Fetch `postgres:19.0` again when it has been rebuilt. Spark image: the same with `apache/spark`.
- **Recorded:** 2026-12-26

### ssl-cert-snakeoil.key

- **What:** A private key lies in the image, so everyone has it.
- **Where:** PostgreSQL image (`/etc/ssl/private/ssl-cert-snakeoil.key`)
- **Fixed in:** not planned; Debian puts this key for trials into the package `ssl-cert`
- **Our assessment:** TLS is off in our PostgreSQL, so nothing uses the key.
- **What to do:** Nothing. When PostgreSQL gets TLS, give it a key of its own.
- **Recorded:** 2026-12-26

### expat

- **Ids:** CVE-2025-66382, CVE-2026-115506, CVE-2026-117610, CVE-2026-118370, CVE-2026-124317, CVE-2026-128241, CVE-2026-134703, CVE-2026-137992, CVE-2026-139881, CVE-2026-141595, CVE-2026-141596, CVE-2026-154165, CVE-2026-41080, CVE-2026-77214, CVE-2026-93990
- **What:** Crafted XML can crash the reader, keep it busy or show its memory.
- **Where:** Spark image
- **Fixed in:** 14 of 15 in newer packages
- **Our assessment:** The library belongs to `fontconfig`, which finds fonts. Only Java runs in the container, and Java does not load this library (looked up in the memory of the running processes).
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
- **Recorded:** 2027-01-01

### pcre2

- **Ids:** CVE-2026-103111, CVE-2026-86145, CVE-2026-89156, CVE-2026-89157, CVE-2026-89158, CVE-2026-89160, CVE-2026-89161
- **What:** Crafted regular expressions write past the end of a buffer.
- **Where:** Spark image
- **Fixed in:** all in newer packages
- **Our assessment:** `wget` and the tools for SELinux use the library, and nobody runs them. Java has its own regular expressions.
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
- **Recorded:** 2027-01-01

### libtirpc

- **Ids:** CVE-2026-104357, CVE-2026-141999, CVE-2026-85231, CVE-2026-85977
- **What:** Crafted network data can fill up the memory of a server for remote procedure calls, or get past its checks.
- **Where:** Spark image
- **Fixed in:** no version yet
- **Our assessment:** The library is for NFS and the like. No such server runs in the container.
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
- **Recorded:** 2027-01-01

### binutils

- **Ids:** CVE-2025-11495, CVE-2025-69645, CVE-2025-69652, CVE-2026-15003, CVE-2026-19548, CVE-2026-3441, CVE-2026-3442, CVE-2026-4647, CVE-2026-6844, CVE-2026-6845, CVE-2026-6846, CVE-2026-90801, CVE-2026-90802, CVE-2026-90803, CVE-2026-90804, CVE-2026-90829, CVE-2026-90830, CVE-2026-90831, CVE-2026-91779, CVE-2026-91780, CVE-2026-91781, CVE-2026-91782
- **What:** Crafted object files can crash the tools for programs in machine code, or make them run foreign code.
- **Where:** Spark image
- **Fixed in:** 12 of 22 in newer packages
- **Our assessment:** Linker, `objdump` and the like are there for building software. Nobody runs them.
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
- **Recorded:** 2027-01-01

### openssl

- **Ids:** CVE-2026-107493, CVE-2026-107495, CVE-2026-107496, CVE-2026-120666, CVE-2026-121481, CVE-2026-121482, CVE-2026-133887, CVE-2026-136763, CVE-2026-35190, CVE-2026-72896, CVE-2026-84785, CVE-2026-84786, CVE-2026-88822, CVE-2026-95690
- **What:** Crafted certificates, signed messages or handshakes can crash a program, and forged messages can pass in some rare ciphers. Three ids concern servers only: two QUIC, one the Suite B setting.
- **Where:** app image; Spark image; PostgreSQL image
- **Fixed in:** app image: no version yet; Spark image: 4 of 7 in newer packages; PostgreSQL image: no version yet
- **Our assessment:** Java has its own cryptography, and the app's process does not load this library (looked up in its memory on 2027-01-01, after a search). PostgreSQL is linked with the library, but its connections are not encrypted here (`ssl` is off), and for passwords it uses only hashes. None of the ids concerns those.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`. App image: a newer Paketo builder.
- **Recorded:** 2027-01-01, more ids on the same day, with the new base of the app image

### CVE-2026-10051

- **What:** Fields sent after the body of one request are still there in the next request of the same connection.
- **Where:** Spark image (`spark-core_2.13-4.3.0.jar`)
- **Fixed in:** 12.0.36 or 12.1.10
- **Our assessment:** Spark's web interface runs on this Jetty but never reads such fields (searched in its jars). Its port is open to this machine only.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

### CVE-2026-45205

- **What:** A configuration file in YAML that refers to itself crashes the program.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`)
- **Fixed in:** 2.15.0
- **Our assessment:** Hadoop reads its settings for metrics with the library, from a file in another format, and there is none. No user gives a configuration file.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

### cyrus-sasl

- **Ids:** CVE-2026-107161, CVE-2026-132138
- **What:** A malicious server can crash a client that logs in to it by DIGEST-MD5 or SCRAM.
- **Where:** Spark image; PostgreSQL image
- **Fixed in:** Spark image: all in newer packages; PostgreSQL image: no version yet
- **Our assessment:** PostgreSQL would use the library to ask an LDAP server about passwords, which is not set up.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`.
- **Recorded:** 2027-01-01

### CVE-2026-18401

- **What:** The parser for JSON that arrives in pieces accepts numbers of any length, which fills the memory.
- **Where:** Spark image (`parquet-jackson-1.17.0.jar`)
- **Fixed in:** 2.21.1 or 2.18.6
- **Our assessment:** Only Vert.x calls this parser (searched in the jars of the image). It belongs to Spark on Kubernetes, which we do not use.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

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

### CVE-2026-6860

- **What:** Made-up server names fill the memory of a server whose certificate is for all names of a domain.
- **Where:** Spark image (`vertx-core-4.5.26.jar`)
- **Fixed in:** 4.5.27 or 5.0.12
- **Our assessment:** Vert.x is Spark's client for Kubernetes, which we do not use. It starts no server.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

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

### lmdb

- **Ids:** CVE-2026-22185
- **What:** A crafted database file is read before its beginning.
- **Where:** Spark image
- **Fixed in:** no version yet
- **Our assessment:** Only tools for DNS use the library, and there are no such files.
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
- **Recorded:** 2027-01-01

### curl

- **Ids:** CVE-2026-111951, CVE-2026-125700
- **What:** A download can empty an existing file; a program that copies a connection can use freed memory.
- **Where:** Spark image
- **Fixed in:** all in newer packages
- **Our assessment:** Nobody runs `curl` in the container, and Java does not use its library.
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
- **Recorded:** 2027-01-01

### CVE-2025-48924

- **Also known as:** GHSA-j288-q9x7-2f5v
- **What:** Looking up a class by a very long name ends in a stack overflow.
- **Where:** Spark image (`commons-lang-2.6.jar`); build (`build-logic`)
- **Fixed in:** 3.18.0
- **Our assessment:** Runs only inside Gradle while building, with class names from the build itself.
- **What to do:** Goes away with an update of the Gradle plugins that bring it.
- **Recorded:** 2026-12-26

### CVE-2026-56746

- **Also known as:** GHSA-6cqp-g7gg-8hr5
- **What:** Requests from forbidden websites get through Netty's check of their origin.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own. The app checks requests in Spring Security.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-57914

- **What:** Deeply nested Kerberos data crashes the program that reads it.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`)
- **Fixed in:** 2.1.2
- **Our assessment:** We use no Kerberos.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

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

### CVE-2026-77421

- **What:** A crafted search pattern makes the editor of the console hang.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jline-3.29.0-jdk8.jar`)
- **Fixed in:** 4.3.1 or 3.30.15
- **Our assessment:** JLine is the console of Spark's interactive shell. We start no shell.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

### jackson-databind: what JSON may set

- **Ids:** CVE-2026-54515, CVE-2026-54516, CVE-2026-54517, CVE-2026-54518, CVE-2026-59888, CVE-2026-59889, GHSA-mhm7-754m-9p8w
- **What:** JSON can set fields that a class hides from it by a view or an annotation.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** newer versions, all of them
- **Our assessment:** It takes a program that reads JSON from strangers into such a class. None of Spark's own classes uses views or unwrapped fields (searched in its jars). Some ignore a field, but the JSON they read is what Spark has written itself: event logs and messages between its processes.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

### wget

- **Ids:** CVE-2021-31879
- **What:** A password can be sent to another server when a download is redirected.
- **Where:** Spark image
- **Fixed in:** all in newer packages
- **Our assessment:** Nobody runs `wget` in the container.
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
- **Recorded:** 2027-01-01

### attr

- **Ids:** CVE-2026-54371
- **What:** A local user can change attributes of foreign files through a link.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** It takes a user inside the container; nobody logs in there.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix.
- **Recorded:** 2027-01-01

### CVE-2024-6763

- **What:** An invalid address can name another host to Jetty than to a browser.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`)
- **Fixed in:** 12.0.12
- **Our assessment:** This Jetty is packed into Hadoop's library for servers of Hadoop, which we do not start. Spark's web interface uses another, newer Jetty.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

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

### p11-kit

- **Ids:** CVE-2026-13757, CVE-2026-18938
- **What:** Crafted messages can crash a program that uses keys on a smart card.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** The library belongs to GnuTLS, which only `dirmngr` uses. It does not run.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix.
- **Recorded:** 2027-01-01

### CVE-2026-116590

- **Also known as:** GHSA-xqrx-qh46-34m7
- **What:** Copying a range outside the data crashes the Java process.
- **Where:** Spark image (`snappy-java-1.1.10.8.jar`); tests (`spark-rules`)
- **Fixed in:** 1.1.10.9
- **Our assessment:** Spark packs with LZ4 unless told otherwise, and we do not change that. Snappy would be used for Parquet files, which we neither read nor write.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### gnupg, signatures

- **Ids:** CVE-2025-68972
- **What:** A signed text can be changed at the end of a line without its signature becoming invalid.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** `gpg` checks the packages when the image is built, which others do. Nothing in the running container checks a signature.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix.
- **Recorded:** 2027-01-01

### CVE-2026-59921

- **Also known as:** GHSA-gcjf-9mgh-3p7g
- **What:** A crafted file name can add headers to an upload that Netty sends.
- **Where:** app image (`spark-connect-client-jvm_2.13-4.3.0.jar`); Spark image (`netty-codec-http-4.2.13.Final.jar`, `spark-connect-client-jvm_2.13-4.3.0.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Nothing here uses Netty's classes for HTTP/1: the app's web server is Tomcat, Spark's web interface runs on Jetty, and Spark Connect speaks HTTP/2 through classes of its own. Nothing sends files with it.
- **What to do:** Wait for a Spark release; in the app image the library is packed into Spark's client, so our build cannot replace it.
- **Recorded:** 2026-12-26

### CVE-2026-83557

- **What:** When JSON names the class to create, a field of the type `Comparable` lets nearly every class through.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** 2.18.10 or 2.21.6 or 2.22.2
- **Our assessment:** It takes a program that lets JSON name a class for such a field. None of Spark's own classes that are made for JSON does (searched in its jars).
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

### CVE-2024-29869

- **What:** Hive writes passwords into a temporary file that other users of the machine can read.
- **Where:** Spark image (`hive-exec-2.3.10-core.jar`)
- **Fixed in:** 4.0.1
- **Our assessment:** We use no Hive: tables are read from PostgreSQL, and rules are written there.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

### CVE-2026-77420

- **What:** A crafted setting for the history makes the console hang.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jline-3.29.0-jdk8.jar`)
- **Fixed in:** 4.3.1 or 3.30.15
- **Our assessment:** JLine is the console of Spark's interactive shell. We start no shell.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

### dash

- **Ids:** CVE-2026-102473, CVE-2026-102474
- **What:** Crafted patterns keep the shell busy, and a crafted escape writes past the end of a buffer.
- **Where:** Spark image
- **Fixed in:** no version yet
- **Our assessment:** The shell runs only the fixed commands of `compose.yaml` and the scripts of the images.
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
- **Recorded:** 2027-01-01

### libxslt

- **Ids:** CVE-2025-10911
- **What:** A crafted stylesheet can crash the program that applies it.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** Only the extension `xml2` of PostgreSQL uses the library, and our database does not have it.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix.
- **Recorded:** 2027-01-01

### tar

- **Ids:** CVE-2026-18477, CVE-2026-18508, CVE-2026-5704
- **What:** Unpacking a crafted archive changes files elsewhere.
- **Where:** Spark image; PostgreSQL image
- **Fixed in:** Spark image: all in newer packages; PostgreSQL image: no version yet
- **Our assessment:** Nothing is unpacked in the running containers.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`.
- **Recorded:** 2027-01-01

### CVE-2026-26032

- **Also known as:** GHSA-j482-hm6j-v5jj
- **What:** Crafted names of a package write files outside the folder that is meant for them.
- **Where:** app image (`ivy-2.5.3.jar`); Spark image (`ivy-2.5.3.jar`); tests (`spark-rules`), app (`gradle.lockfile`)
- **Fixed in:** 2.6.0
- **Our assessment:** It takes a repository of the kind `packager`. Spark uses Ivy for the option `--packages` only, which we do not give: the one library it needs is in the image. Nobody can name a package to the app.
- **What to do:** Wait for a Spark release; the app gets the library from Spark's client.
- **Recorded:** 2027-01-01

### CVE-2026-106450

- **Also known as:** GHSA-gm45-99xc-r7wv
- **What:** Many tiny frames reserve megabytes each and keep the processor busy.
- **Where:** Spark image (`lz4-java-1.11.0.jar`); tests (`spark-rules`)
- **Fixed in:** 1.11.4
- **Our assessment:** Spark unpacks with LZ4 only what its own processes have packed a moment before (data moved between them, checkpoints). No user sends LZ4 data: uploads are text, CSV or `.tab`.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-106452

- **Also known as:** GHSA-4v53-57pg-c464
- **What:** A crafted header reserves up to 2 GB of memory.
- **Where:** Spark image (`lz4-java-1.11.0.jar`); tests (`spark-rules`)
- **Fixed in:** 1.11.2
- **Our assessment:** Spark unpacks with LZ4 only what its own processes have packed a moment before (data moved between them, checkpoints). No user sends LZ4 data: uploads are text, CSV or `.tab`.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-106453

- **Also known as:** GHSA-6cx8-rjf8-pr8g
- **What:** Five crafted bytes reserve 1 GB of memory.
- **Where:** Spark image (`lz4-java-1.11.0.jar`); tests (`spark-rules`)
- **Fixed in:** 1.11.2
- **Our assessment:** Spark unpacks with LZ4 only what its own processes have packed a moment before (data moved between them, checkpoints). No user sends LZ4 data: uploads are text, CSV or `.tab`.
- **What to do:** Wait for a Spark release.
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

### CVE-2026-6790

- **What:** A request can name two different hosts, and programs behind Jetty may trust the wrong one.
- **Where:** Spark image (`spark-core_2.13-4.3.0.jar`)
- **Fixed in:** 12.0.35 or 12.1.9
- **Our assessment:** Spark's web interface has one site for every host name and no login that could send someone elsewhere. Its port is open to this machine only.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

### CVE-2026-73508

- **Also known as:** GHSA-mfg7-5gfp-c4w3
- **What:** Malformed DNS answers leave memory behind.
- **Where:** Spark image (`netty-codec-dns-4.2.13.Final.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.16.Final
- **Our assessment:** Netty's own name lookup has to be chosen by a program. gRPC and Spark ask Java for addresses, and here they look up only the names of our own containers. That they do so is known from their design, not tried.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### CVE-2026-8384

- **What:** A crafted address reaches a program behind Jetty with `..` still in it.
- **Where:** Spark image (`spark-core_2.13-4.3.0.jar`)
- **Fixed in:** 12.0.35 or 12.1.9
- **Our assessment:** Jetty itself serves no wrong file. Spark's web interface protects no part of itself by its address: whoever reaches the port sees all of it. The port is open to this machine only.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

### jackson-databind: names that are looked up

- **Ids:** CVE-2026-19032, CVE-2026-54514, CVE-2026-77310
- **What:** JSON can make the reader look up a host name or open a path, when it reads into a field of that type.
- **Where:** Spark image (`hadoop-client-runtime-3.5.0.jar`, `jackson-databind-2.21.2.jar`, `parquet-jackson-1.17.0.jar`)
- **Fixed in:** newer versions, all of them
- **Our assessment:** It takes a program that reads JSON from strangers into such a field. Of Spark's own classes that are made for JSON, only one of the external shuffle service has one (searched in its jars), and we do not start that service.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2027-01-01

### bzip2

- **Ids:** CVE-2026-42250
- **What:** The tool `bzip2recover` can be crashed with a crafted file.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** Nobody runs the tool.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix.
- **Recorded:** 2027-01-01

### linux-pam

- **Ids:** CVE-2026-54411
- **What:** Passwords kept in a file of the module `pam_userdb` can be guessed from the time a check takes.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** PostgreSQL checks its passwords itself. The module is not set up.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix.
- **Recorded:** 2027-01-01

### CVE-2026-45536

- **Also known as:** GHSA-w573-9ffj-6ff9
- **What:** A program on the same machine can use up a process's open files through a local socket.
- **Where:** Spark image (`netty-transport-native-epoll-4.2.13.Final-linux-aarch_64.jar`, `netty-transport-native-epoll-4.2.13.Final-linux-riscv64.jar`, `netty-transport-native-epoll-4.2.13.Final-linux-x86_64.jar`, `netty-transport-native-kqueue-4.2.13.Final-osx-aarch_64.jar`, `netty-transport-native-kqueue-4.2.13.Final-osx-x86_64.jar`); tests (`spark-rules`)
- **Fixed in:** 4.2.15.Final
- **Our assessment:** It takes Netty's local sockets with passing of files, which Spark does not use as far as we know; its processes talk over TCP.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

### gnutls

- **Ids:** CVE-2026-127039, CVE-2026-127040, CVE-2026-127231, CVE-2026-67693, CVE-2026-88647, CVE-2026-88648, CVE-2026-95184, CVE-2026-95210
- **What:** Crafted certificates can pass as valid or crash a program.
- **Where:** Spark image; PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** Only `dirmngr`, `curl` and the LDAP client in the Spark image use the library. None of them runs.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`.
- **Recorded:** 2027-01-01

### icu

- **Ids:** CVE-2026-137326
- **What:** A converter for an old character set of the X window system can use freed memory.
- **Where:** Spark image; PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** It takes a program that asks for that character set by a name from outside. PostgreSQL uses ICU to sort and compare texts, and our database has no ICU collation. In the Spark image Java does not load the library.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix. Spark image: the same with `apache/spark`.
- **Recorded:** 2027-01-01

### less

- **Ids:** CVE-2026-145754
- **What:** Crafted text can send commands to the terminal it is shown in.
- **Where:** PostgreSQL image
- **Fixed in:** no version yet
- **Our assessment:** Nobody reads files inside the container.
- **What to do:** Fetch `postgres:19.0` again when it has been rebuilt with a fix.
- **Recorded:** 2027-01-01

### rtmpdump

- **Ids:** CVE-2026-112060, CVE-2026-112061
- **What:** A crafted video stream is read past its end.
- **Where:** Spark image
- **Fixed in:** no version yet
- **Our assessment:** The library belongs to `curl`, which nobody runs.
- **What to do:** Fetch `apache/spark:4.3.0-scala2.13-java21-ubuntu` again when it has been rebuilt.
- **Recorded:** 2027-01-01

### CVE-2026-106449

- **Also known as:** GHSA-343h-94h5-c4wr
- **What:** Many empty blocks in a row end in a stack overflow.
- **Where:** Spark image (`lz4-java-1.11.0.jar`); tests (`spark-rules`)
- **Fixed in:** 1.11.4
- **Our assessment:** Spark unpacks with LZ4 only what its own processes have packed a moment before (data moved between them, checkpoints). No user sends LZ4 data: uploads are text, CSV or `.tab`.
- **What to do:** Wait for a Spark release.
- **Recorded:** 2026-12-26

## What the fields mean

- **Id:** the CVE number, or the GHSA number when there is none. `make audit` prints GHSA numbers and `make trivy` CVE numbers, so an entry names both, and a search for either finds it.
- **Scanner severity:** as published, with its CVSS score; the highest when the scanners differ or an entry has several ids.
- **False-positive:** `yes` only when the scanner is wrong and the vulnerable code is not there. A real vulnerability that cannot hurt us is `no`, with our severity `none`.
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

To find what is new, let Trivy write JSON (`--format json`) and compare its ids with those in this file. Which system libraries a Java process has loaded is in `/proc/<pid>/maps`; the app's image has no shell, so read it from a second container (`--pid=container:greedy-app-1 --cap-add SYS_PTRACE`).

Packages of the operating system and ready-made programs in images that we take as they are share one entry for each package, which lists all its ids. So do ids of one library that hold for the same reason. A package has two entries when some of its ids are false positives and others are not.

`make trivy` reports Medium, High and Critical **(owner, 2026-12-31)**. Lower findings are here when `make audit` reports them, and otherwise not.
