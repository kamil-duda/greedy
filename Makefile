# Developer commands. `make` lists them.
# build, lint, format, test*, coverage, golden, deps-updates, run*, lock and clean drive the Gradle build of the rewrite
# through the wrapper (JDK 21); test, test-it and test-one (when an integration test matches) need Docker for
# Testcontainers; audit runs OSV-Scanner in Docker; trivy needs Trivy on the host; run, run-dev and up start the Compose
# stack.
# legacy-* targets build, test and run the 2017 code in Docker (JDK 8 + MongoDB 4.4); no local JDK needed.
# Pass extra Maven arguments with ARGS, e.g. make legacy-test ARGS='-Dlegacy.spark.master=local[1]'.

GRADLE := ./gradlew
# `docker compose` when the plugin works, otherwise the standalone docker-compose (the case on the author's machine).
COMPOSE := $(shell docker compose version >/dev/null 2>&1 && echo 'docker compose' || echo docker-compose)
DB_SERVICES    := postgres
SPARK_SERVICES := spark-volumes spark-master spark-worker spark-connect spark-history
# Written before `make test-one` runs; a test result newer than it shows that some test matched. Results go to one
# file per test class; TEST-Gradle-Test-Run-*.xml is the run's own suite, where the ScalaTest engine reports each suite
# whose tests a pattern starting with * filtered out as one test, so it does not count.
TEST_ONE_STAMP := build/test-one.stamp
OSV_SCANNER_IMAGE := ghcr.io/google/osv-scanner:v2.7.0
# Trivy is installed on the host (e.g. brew install trivy); it reaches the local images through DOCKER_HOST
TRIVY := trivy
# The severities make trivy reports, e.g. make trivy TRIVY_SEVERITY=LOW,MEDIUM,HIGH,CRITICAL
TRIVY_SEVERITY ?= HIGH,CRITICAL
# The lockfiles of the Gradle build (legacy/ has none), evaluated when a recipe uses it. make audit names their type:
# OSV-Scanner recognizes gradle.lockfile and buildscript-gradle.lockfile by name, not settings-gradle.lockfile.
LOCKFILES = $(shell git ls-files '*gradle.lockfile' ':!legacy/')

LEGACY_MVN_IMAGE   := maven:3.8.8-eclipse-temurin-8
LEGACY_JRE_IMAGE   := eclipse-temurin:8-jre
LEGACY_MONGO_IMAGE := mongo:4.4
LEGACY_MONGO       := greedy-legacy-mongo
LEGACY_APP         := greedy-legacy-app
LEGACY_M2          := greedy-legacy-m2

# Maven runs inside the MongoDB container's network, so tests reach MongoDB on localhost:27017.
# $(value ARGS) passes ARGS to the shell unexpanded, so a regex such as '^public/lenses$' keeps its $.
LEGACY_MVN = docker run --rm --name greedy-legacy-mvn --network container:$(LEGACY_MONGO) \
	-v "$(CURDIR)":/src -v $(LEGACY_M2):/root/.m2 -w /src/legacy $(LEGACY_MVN_IMAGE) mvn -B $(value ARGS)

.DEFAULT_GOAL := help
.PHONY: help build lint format test test-unit test-it test-one coverage golden golden-update acceptance audit trivy deps-updates run run-dev
.PHONY: lock clean
.PHONY: env-file db-up db-down spark-up spark-down spark-ui stack-check image up down
.PHONY: legacy-mongo legacy-build legacy-up legacy-down legacy-test legacy-test-one legacy-coverage legacy-golden

help: ## List available targets
	@grep -E '^[a-zA-Z_-]+:.*## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*## "}; {printf "  %-18s %s\n", $$1, $$2}'

build: ## Gradle build: compile, lint, collect guard, unit tests and coverage thresholds of every module (no Docker)
	$(GRADLE) build

lint: ## Check formatting (Spotless: scalafmt, ktlint), scalafix, detekt and the collect guard; part of build
	$(GRADLE) spotlessCheck checkScalafix detekt :spark-rules:collectGuard

format: ## Apply scalafmt, ktlint and scalafix fixes
	$(GRADLE) spotlessApply scalafix

test: ## All tests: unit tests, then the integration tests (Docker)
	$(GRADLE) test integrationTest

test-unit: ## Unit tests of every module (no Docker)
	$(GRADLE) test

test-it: ## Integration tests: spark-rules specs over Spark Connect, app *IT against PostgreSQL (Testcontainers)
	$(GRADLE) integrationTest

# --tests applies to the task named just before it, so each task gets its own copy
test-one: ## Tests (unit and integration) matching a Gradle --tests pattern: make test-one T='*ModeAndHeuristicSpec' (ScalaTest: by class)
	@[ -n '$(T)' ] || { echo "usage: make test-one T=<pattern>" >&2; exit 2; }
	@mkdir -p $(dir $(TEST_ONE_STAMP)) && touch $(TEST_ONE_STAMP)
	$(GRADLE) test --tests '$(T)' integrationTest --tests '$(T)' -PtestOne
	@[ -n "$$(find */build/test-results -name 'TEST-*.xml' ! -name 'TEST-Gradle-Test-Run-*' -newer $(TEST_ONE_STAMP) \
		2>/dev/null | head -n 1)" ] || { echo "no test matched $(T)" >&2; exit 1; }

coverage: ## Coverage reports and thresholds of the unit tests: scoverage (spark-rules), Kover (app); part of build
	$(GRADLE) :spark-rules:checkScoverage :app:koverHtmlReport :app:koverVerify
	@echo "spark-rules: spark-rules/build/reports/scoverage/index.html"
	@echo "app:         app/build/reports/kover/html/index.html"

# --continue runs the format check even though the engine's fails. Every test task declares golden/ as an input, so a
# repeated run is up to date only when neither the code nor the corpus changed.
golden: ## Golden corpus: the engine and the reference implementation (one test per case), the legacy formats, engine vs reference on 100 wide generated tables; G=<regex> on input ids
	$(GRADLE) --continue :spark-rules:golden $(if $(G),-Pgolden.include='$(G)') \
		:app:test --tests 'org.kduda.greedy.app.export.GoldenFormatsTest'

# One after the other: both measure the same server
acceptance: db-up spark-up ## Acceptance runs on the local stack (started first): the engine alone (job counts, speed, nursery, checkpoint release), then runs through PostgreSQL
	set -a; . ./.env; set +a; $(GRADLE) :spark-rules:acceptance :app:acceptance

golden-update: ## Rewrite the golden outputs registry change R=<n> changes (2, 3, 10-15), from the reference implementation; DRY=1 reports only
	@test -n "$(R)" || { echo "usage: make golden-update R=<registry number> [DRY=1]"; exit 2; }
	$(GRADLE) :spark-rules:goldenUpdate -Pgolden.registry=$(R) $(if $(DRY),-Pgolden.dryRun=true) --console=plain

audit: ## Scan the Gradle lockfiles for known vulnerabilities (OSV-Scanner in Docker); fails on findings
	docker run --rm -v "$(CURDIR)":/src:ro -w /src $(OSV_SCANNER_IMAGE) scan source \
		$(addprefix -L gradle.lockfile:,$(LOCKFILES))

# A report, never a gate: Trivy exits 0 whatever it finds (only a failure of the scan itself fails the target). The
# repository scan leaves out legacy/ (deleted at the end of Phase 4), golden/ (data), build outputs and the generated .env (its
# password would be printed); the images come from compose.yaml and are skipped until they exist locally.
trivy: env-file ## Trivy scans (local trivy): repository dependencies, secrets and misconfigurations, then the stack's images
	@command -v $(TRIVY) >/dev/null || { echo "trivy is not installed (brew install trivy)" >&2; exit 1; }
	$(TRIVY) fs --scanners vuln,secret,misconfig --severity $(TRIVY_SEVERITY) \
		--skip-dirs legacy --skip-dirs golden --skip-dirs '**/build' --skip-dirs '**/.gradle' --skip-dirs .superpowers \
		--skip-files .env .
	@for image in $$($(COMPOSE) --profile app config --images | sort -u); do \
		if docker image inspect "$$image" >/dev/null 2>&1; then \
			echo "== $$image"; $(TRIVY) image --scanners vuln,secret --severity $(TRIVY_SEVERITY) "$$image" || exit 1; \
		else \
			echo "skip $$image: not present locally (make db-up, make spark-up, make image)"; \
		fi; \
	done

deps-updates: ## Report newer stable versions of the dependencies and plugins (the build, then build-logic)
	$(GRADLE) dependencyUpdates
	$(GRADLE) -p build-logic dependencyUpdates

# .env is sourced in the recipe's shell, so bootRun (through the Gradle daemon) gets GREEDY_DB_PASSWORD
run: db-up spark-up ## Run the app on http://127.0.0.1:8081 against the local stack (started first)
	set -a; . ./.env; set +a; $(GRADLE) :app:bootRun

run-dev: db-up spark-up ## Like run, with profile dev: devtools restarts, DEBUG logging for org.kduda.greedy
	set -a; . ./.env; set +a; SPRING_PROFILES_ACTIVE=dev $(GRADLE) :app:bootRun

lock: ## Rewrite the dependency lockfiles (gradle.lockfile in every module and in build-logic)
	$(GRADLE) resolveAndLockAll --write-locks
	$(GRADLE) -p build-logic resolveAndLockAll --write-locks

clean: ## Delete the Gradle build outputs and legacy/target
	$(GRADLE) clean
	rm -rf legacy/target

# Generated once, never overwritten: delete .env to get new passwords (the pgdata volume keeps the owner's old one).
.env:
	@# Through a temporary file, so a failing make-env.sh never leaves an empty .env behind
	docker/stack/make-env.sh > $@.tmp && mv $@.tmp $@ || { rm -f $@.tmp; exit 1; }
	@echo "wrote .env"

# The targets that read .env: an .env written before a key joined .env.example gets that key, nothing else changes
env-file: .env
	@docker/stack/make-env.sh --complete .env

db-up: env-file ## Start PostgreSQL 18 on 127.0.0.1:5432 and wait until it is healthy
	$(COMPOSE) up -d --wait $(DB_SERVICES)

db-down: ## Stop and remove the PostgreSQL container (the pgdata volume stays)
	$(COMPOSE) rm -sf $(DB_SERVICES)

spark-up: env-file ## Start the Spark master, worker, Connect server and History Server and wait until healthy
	$(COMPOSE) up -d --build --wait $(SPARK_SERVICES)

spark-down: ## Stop and remove the Spark containers (the volumes stay)
	$(COMPOSE) rm -sf $(SPARK_SERVICES)

spark-ui: ## Print the Spark UI URLs and the Spark Connect address
	@echo "master UI       http://localhost:8090"
	@echo "worker UI       http://localhost:8091"
	@echo "driver UI       http://localhost:4040"
	@echo "history server  http://localhost:18080"
	@echo "Spark Connect   sc://localhost:15002"

stack-check: ## Check that PostgreSQL and every Spark service are up and configured (OK/FAIL per check)
	@COMPOSE='$(COMPOSE)' docker/stack/check.sh

image: ## Build the app image greedy-app:dev (Paketo buildpacks; the first run pulls the builder)
	$(GRADLE) :app:bootBuildImage

up: env-file image ## Start the whole stack, app included, and wait for http://127.0.0.1:8081/actuator/health
	$(COMPOSE) --profile app up -d --build --wait
	@for i in $$(seq 1 120); do \
		curl -fs http://127.0.0.1:8081/actuator/health | rg -q '"status":"UP"' && { echo "app is UP"; exit 0; }; sleep 1; \
	done; echo "app did not become healthy; see: $(COMPOSE) logs app" >&2; exit 1

down: ## Stop and remove every container of the stack, app included (the volumes stay)
	$(COMPOSE) --profile app down

legacy-mongo: ## Start MongoDB 4.4 for the legacy app and tests (no-op if running)
	@if [ "$$(docker inspect -f '{{.State.Running}}' $(LEGACY_MONGO) 2>/dev/null)" != "true" ]; then \
		docker rm -f $(LEGACY_MONGO) >/dev/null 2>&1 || true; \
		docker run -d --name $(LEGACY_MONGO) -p 127.0.0.1:27017:27017 -p 127.0.0.1:8080:8080 $(LEGACY_MONGO_IMAGE) >/dev/null && \
		echo "started $(LEGACY_MONGO)"; \
	fi

legacy-build: legacy-mongo ## Build legacy/target/greedy-0.0.1.jar (tests skipped)
	$(LEGACY_MVN) -DskipTests package

legacy-up: legacy-build ## Run the legacy app on http://localhost:8080
	@docker rm -f $(LEGACY_APP) >/dev/null 2>&1 || true
	docker run -d --name $(LEGACY_APP) --network container:$(LEGACY_MONGO) -v "$(CURDIR)":/src -w /src/legacy \
		$(LEGACY_JRE_IMAGE) java -jar target/greedy-0.0.1.jar
	@echo "waiting for http://localhost:8080 ..."; \
	for i in $$(seq 1 120); do curl -s -o /dev/null http://localhost:8080/ && exit 0; sleep 1; done; \
	echo "legacy app did not start; see: docker logs $(LEGACY_APP)"; exit 1

legacy-down: ## Stop and remove the legacy app and MongoDB containers
	-@docker rm -f $(LEGACY_APP) $(LEGACY_MONGO) >/dev/null 2>&1

legacy-test: legacy-mongo ## Unit + integration tests and the coverage check (about 6 min)
	@rm -f legacy/target/jacoco.exec  # JaCoCo appends; start fresh so coverage reflects this suite run only
	$(LEGACY_MVN) verify

legacy-test-one: legacy-mongo ## One test: make legacy-test-one T=HeuristicsMTest#shouldReturnValidRules (comma-separate classes)
	$(LEGACY_MVN) test -Dtest='$(T)' -DfailIfNoTests=false

# Writes to legacy/target/golden-legacy, never to golden/outputs: since the first registry change, golden/outputs holds
# legacy outputs plus registry changes, and a legacy run would undo them
legacy-golden: legacy-mongo ## Legacy outputs of every golden case into legacy/target/golden-legacy: two runs, determinism report (1-2 h)
	$(LEGACY_MVN) test -Dtest=GoldenGenerator -DfailIfNoTests=false -Dgolden.out=target/golden-legacy \
		-Dlegacy.spark.master='local[4]' -Dlegacy.spark.shufflePartitions=200
	$(LEGACY_MVN) test -Dtest=GoldenGenerator -DfailIfNoTests=false -Dgolden.out=target/golden-run-b \
		-Dlegacy.spark.master='local[1]' -Dlegacy.spark.shufflePartitions=1
	$(LEGACY_MVN) test -Dtest=GoldenCompare -DfailIfNoTests=false -Dgolden.a=target/golden-legacy -Dgolden.b=target/golden-run-b
	python3 -I golden/scripts/find_mcd_ties.py --inputs golden/inputs --out legacy/target/golden-legacy/mcd-ties.json

legacy-coverage: legacy-test ## Tests + JaCoCo report (legacy/target/site/jacoco/index.html) and a per-package summary
	@awk -F, 'NR > 1 { bm[$$2] += $$6; bc[$$2] += $$7; lm[$$2] += $$8; lc[$$2] += $$9 } \
	  END { for (p in lm) { l = lm[p] + lc[p]; b = bm[p] + bc[p]; \
	    printf "  %-48s lines %5.1f%%  branches %s\n", p, (l ? 100 * lc[p] / l : 0), (b ? sprintf("%5.1f%%", 100 * bc[p] / b) : "    -") } }' \
	  legacy/target/site/jacoco/jacoco.csv | sort
