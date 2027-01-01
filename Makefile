# Developer commands. `make` lists them.
# build, lint, format, test*, coverage, golden, deps-updates, run*, lock and clean drive the Gradle build of the rewrite
# through the wrapper (JDK 21); test, test-it and test-one (when an integration test matches) need Docker for
# Testcontainers; audit runs OSV-Scanner in Docker; trivy and sast need Trivy and OpenGrep on the host; run, run-dev and
# up start the Compose stack.

GRADLE := ./gradlew
# `docker compose` when the plugin works, otherwise the standalone docker-compose (the case on the author's machine).
COMPOSE := $(shell docker compose version >/dev/null 2>&1 && echo 'docker compose' || echo docker-compose)
# The time zone of this machine, for the app's container (compose.yaml): Europe/Warsaw from /…/zoneinfo/Europe/Warsaw
export GREEDY_TIME_ZONE ?= $(shell readlink /etc/localtime | sed 's|.*/zoneinfo/||')
DB_SERVICES    := postgres
SPARK_SERVICES := spark-volumes spark-master spark-worker spark-connect spark-history
# Written before `make test-one` runs; a test result newer than it shows that some test matched. Results go to one
# file per test class; TEST-Gradle-Test-Run-*.xml is the run's own suite, where the ScalaTest engine reports each suite
# whose tests a pattern starting with * filtered out as one test, so it does not count.
TEST_ONE_STAMP := build/test-one.stamp
OSV_SCANNER_IMAGE := ghcr.io/google/osv-scanner:v2.8.1
# Draws the diagrams of the documents; about 2 GB on disk
MERMAID_IMAGE := minlag/mermaid-cli:12.0.1
# Trivy is installed on the host (e.g. brew install trivy); it reaches the local images through DOCKER_HOST
TRIVY := trivy
# The severities make trivy reports, e.g. make trivy TRIVY_SEVERITY=HIGH,CRITICAL
TRIVY_SEVERITY ?= MEDIUM,HIGH,CRITICAL
# OpenGrep is installed on the host (https://github.com/opengrep/opengrep/releases)
OPENGREP := opengrep
# The rules make sast applies: a commit of github.com/semgrep/semgrep-rules, so that results repeat. Their license (Semgrep
# Rules License 1.0) allows internal use but no distribution: they are fetched into build/ and never committed.
SAST_RULES_COMMIT := 8e3789bcfc99d0a602e2a3537819476adeeca843
SAST_RULES := build/sast-rules/$(SAST_RULES_COMMIT)
SAST_SETS := kotlin scala java javascript html dockerfile yaml/docker-compose bash generic
# The lockfiles of the Gradle build, evaluated when a recipe uses it. make audit names their type:
# OSV-Scanner recognizes gradle.lockfile and buildscript-gradle.lockfile by name, not settings-gradle.lockfile.
LOCKFILES = $(shell git ls-files '*gradle.lockfile')

.DEFAULT_GOAL := help
.PHONY: help build lint format verify test test-unit test-it test-one coverage golden golden-update acceptance audit trivy sast deps-updates run
.PHONY: run-dev lock clean benchmark benchmark-report docs-check
.PHONY: env-file db-up db-down spark-up spark-down spark-ui stack-check image up smoke down

help: ## List available targets
	@grep -E '^[a-zA-Z_-]+:.*## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*## "}; {printf "  %-18s %s\n", $$1, $$2}'

build: ## Gradle build: compile, lint, collect guard, unit tests and coverage thresholds of every module (no Docker)
	$(GRADLE) build

lint: ## Check formatting (Spotless: scalafmt, ktlint), scalafix, detekt and the collect guard; part of build
	$(GRADLE) spotlessCheck checkScalafix detekt :spark-rules:collectGuard

format: ## Apply scalafmt, ktlint and scalafix fixes
	$(GRADLE) spotlessApply scalafix

# Without the golden corpus: only a change to the engine's logic, its libraries or golden/ can change that (make golden),
# and Gradle would run it after a changed comment too
verify: ## What every change has to pass: build and the integration tests, in one Gradle call; modules that the change does not touch are left out
	$(GRADLE) --parallel --continue build integrationTest

test: ## All tests: unit tests, then the integration tests (Docker)
	$(GRADLE) test integrationTest

test-unit: ## Unit tests of every module (no Docker)
	$(GRADLE) test

test-it: ## Integration tests: spark-rules specs over Spark Connect, app *IT against PostgreSQL (Testcontainers); a module is left out while nothing its tests depend on has changed since they passed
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
acceptance: db-up spark-up ## Acceptance runs on the local stack (started first): the engine alone (job counts, speed, nursery, mushroom, checkpoint release), then runs through PostgreSQL
	set -a; . ./.env; set +a; $(GRADLE) :spark-rules:acceptance :app:acceptance

# Alone on the machine: the Connect server starts anew before each case, so nothing else may use it
benchmark: spark-up ## Measure time and memory of the engine on the local Spark services: make benchmark L=before (or after) [CASES=<regex>]; about an hour
	@test -n "$(L)" || { echo "usage: make benchmark L=<name of the series> [CASES=<regex>]" >&2; exit 2; }
	$(GRADLE) :spark-rules:benchmark -Pbenchmark.label='$(L)' $(if $(CASES),-Pbenchmark.cases='$(CASES)')

benchmark-report: ## Draw the charts of docs/benchmarks/engine-optimizations.md and fill its tables from the measured series
	$(GRADLE) :spark-rules:benchmarkReport

golden-update: ## Rewrite the golden outputs registry change R=<n> changes (2, 3, 6, 7, 9-15), from the reference implementation; DRY=1 reports only
	@test -n "$(R)" || { echo "usage: make golden-update R=<registry number> [DRY=1]"; exit 2; }
	$(GRADLE) :spark-rules:goldenUpdate -Pgolden.registry=$(R) $(if $(DRY),-Pgolden.dryRun=true) --console=plain

audit: ## Scan the Gradle lockfiles for known vulnerabilities (OSV-Scanner in Docker); fails on findings
	docker run --rm -v "$(CURDIR)":/src:ro -w /src $(OSV_SCANNER_IMAGE) scan source \
		$(addprefix -L gradle.lockfile:,$(LOCKFILES))

# A report, never a gate: Trivy exits 0 whatever it finds (only a failure of the scan itself fails the target). The
# repository scan leaves out golden/ (data), build outputs and the generated .env (its
# password would be printed); the images come from compose.yaml and are skipped until they exist locally.
trivy: env-file ## Trivy scans (local trivy): repository dependencies, secrets and misconfigurations, then the stack's images
	@command -v $(TRIVY) >/dev/null || { echo "trivy is not installed (brew install trivy)" >&2; exit 1; }
	$(TRIVY) fs --scanners vuln,secret,misconfig --severity $(TRIVY_SEVERITY) \
		--skip-dirs golden --skip-dirs '**/build' --skip-dirs '**/.gradle' --skip-dirs .superpowers \
		--skip-files .env .
	@for image in $$($(COMPOSE) --profile app config --images | sort -u); do \
		if docker image inspect "$$image" >/dev/null 2>&1; then \
			echo "== $$image"; $(TRIVY) image --scanners vuln,secret --severity $(TRIVY_SEVERITY) "$$image" || exit 1; \
		else \
			echo "skip $$image: not present locally (make db-up, make spark-up, make image)"; \
		fi; \
	done

# A report, never a gate, as trivy. The files are named one by one, because OpenGrep leaves out tests otherwise: also
# those not committed yet, but not those that git knows and are deleted. golden/ and datasets/ are data, and what git
# ignores (build outputs, .env) is not named. Nothing of the project leaves the machine.
sast: $(SAST_RULES) ## Static analysis of our own code (local OpenGrep): what docs/static-analysis.md explains is known
	@command -v $(OPENGREP) >/dev/null || { echo "opengrep is not installed (github.com/opengrep/opengrep)" >&2; exit 1; }
	@git ls-files -z -co --exclude-standard -- ':!golden' ':!datasets' \
		| xargs -0 sh -c 'for file; do [ ! -f "$$file" ] || printf "%s\0" "$$file"; done' sh \
		| xargs -0 $(OPENGREP) scan $(addprefix --config $(SAST_RULES)/,$(SAST_SETS))

# git checks what it fetches against the commit's hash
$(SAST_RULES):
	rm -rf $@.tmp && git init -q $@.tmp
	cd $@.tmp && git fetch -q --depth 1 https://github.com/semgrep/semgrep-rules $(SAST_RULES_COMMIT) \
		&& git archive -o rules.tar FETCH_HEAD && tar -xf rules.tar && rm -rf rules.tar .git
	mv $@.tmp $@

# The pictures stay in the container, which has no network and cannot write into the repository. Each file is named before
# it is drawn, because the program's own message does not say which one is wrong.
docs-check: ## Check the documents: every diagram can be drawn (mermaid-cli in Docker), no link leads nowhere
	@for file in $$(git ls-files -co --exclude-standard -- '*.md' | xargs awk '/^```mermaid/ { print FILENAME; nextfile }'); do \
		echo "== $$file"; \
		docker run --rm --network none --tmpfs /tmp:mode=1777 -v "$(CURDIR)":/repo:ro $(MERMAID_IMAGE) \
			-q -i "/repo/$$file" -o /tmp/drawn.md || exit 1; \
	done
	@python3 config/check-links.py

# A report, never a gate. The full reports, with the libraries that others bring along, are in build/dependencyUpdates and
# build-logic/build/dependencyUpdates.
deps-updates: ## List the pinned versions (libraries, plugins, Gradle, Docker images) that have a newer stable one
	@$(GRADLE) -q -p build-logic dependencyUpdates
	@$(GRADLE) -q pinnedVersions

# .env is sourced in the recipe's shell, so bootRun (through the Gradle daemon) gets GREEDY_DB_PASSWORD
run: db-up spark-up ## Run the app on http://127.0.0.1:8081 against the local stack (started first)
	set -a; . ./.env; set +a; $(GRADLE) :app:bootRun

run-dev: db-up spark-up ## Like run, with profile dev: devtools restarts, DEBUG logging for org.kduda.greedy
	set -a; . ./.env; set +a; SPRING_PROFILES_ACTIVE=dev $(GRADLE) :app:bootRun

lock: ## Rewrite the dependency lockfiles (gradle.lockfile in every module and in build-logic)
	$(GRADLE) resolveAndLockAll --write-locks
	$(GRADLE) -p build-logic resolveAndLockAll --write-locks

clean: ## Delete the Gradle build outputs
	$(GRADLE) clean

# Generated once, never overwritten: delete .env to get new passwords (the pgdata volume keeps the owner's old one).
.env:
	@# Through a temporary file, so a failing make-env.sh never leaves an empty .env behind
	docker/stack/make-env.sh > $@.tmp && mv $@.tmp $@ || { rm -f $@.tmp; exit 1; }
	@echo "wrote .env"

# The targets that read .env: an .env written before a key joined .env.example gets that key, nothing else changes
env-file: .env
	@docker/stack/make-env.sh --complete .env

db-up: env-file ## Start PostgreSQL on 127.0.0.1:5432 and wait until it is healthy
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
		curl -fs http://127.0.0.1:8081/actuator/health | grep -q '"status":"UP"' && { echo "app is UP"; exit 0; }; sleep 1; \
	done; echo "app did not become healthy; see: $(COMPOSE) logs app" >&2; exit 1

smoke: ## Try the running stack (make up) as a user would: upload, search, download; needs the admin's password
	@COMPOSE='$(COMPOSE)' docker/stack/smoke.sh

down: ## Stop and remove every container of the stack, app included (the volumes stay)
	$(COMPOSE) --profile app down
