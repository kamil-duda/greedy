package org.kduda.greedy.app.export

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.domain.OwnerId
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.app.runs.RunRepository
import org.kduda.greedy.app.runs.SparkStack
import org.kduda.greedy.rules.Heuristic
import org.kduda.greedy.rules.Mode
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Path

/** Rules a page at a time, from PostgreSQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DirtiesContext
class RuleListingIT {
	@Autowired
	private lateinit var listing: RuleListing

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var runs: RunRepository

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val owner by lazy { TestUsers.create(jdbc, "listing") }

	private fun run(): RunId {
		val file = store.store(owner, "x.csv", "a,b,d\n1,2,y\n".byteInputStream())
		return checkNotNull(runs.create(owner, file, Mode.INFORMATION_SYSTEM, Heuristic.M)).id
	}

	/** Writes a rule as Spark does, without its id. */
	private fun rule(
		run: RunId,
		decision: String,
		support: Long,
		vararg values: String,
		column: Int = 2,
	) = TestStack.superuser().use { connection ->
		val sql =
			"insert into rules (run_id, owner_id, decision_attr, condition_attrs, condition_values, decision, " +
				"support, length) " +
				"values (?, ?, ?, ?, ?, ?, ?, ?)"
		connection.prepareStatement(sql).use {
			it.setLong(1, run.value)
			it.setLong(2, owner.value)
			it.setInt(3, column)
			it.setArray(4, connection.createArrayOf("int", Array(values.size) { i -> i }))
			it.setArray(5, connection.createArrayOf("text", values))
			it.setString(6, decision)
			it.setLong(7, support)
			it.setInt(8, values.size)
			it.executeUpdate()
		}
	}

	/** Many rules, of which many are equal in what they are sorted by. */
	private fun many(run: RunId) =
		SparkStack.execute(
			"insert into rules (run_id, owner_id, decision_attr, condition_attrs, condition_values, decision, " +
				"support, length) " +
				"select ${run.value}, ${owner.value}, i % 3, '{0}', array['v' || i], 'd' || i, i % 7, 1 + i % 4 " +
				"from generate_series(1, $MANY) i",
		)

	private fun page(
		run: RunId,
		query: RuleQuery = RuleQuery(),
		owner: OwnerId = this.owner,
	) = listing.page(owner, run, COLUMNS, query)

	/** All pages, one after the other. */
	private fun walk(
		run: RunId,
		query: RuleQuery,
	): List<List<Rule>> =
		generateSequence(page(run, query)) { page ->
			page.next?.let {
				page(run, query.copy(after = it))
			}
		}.map { it.rules }.toList()

	private fun found(
		run: RunId,
		text: String,
	) = page(run, RuleQuery(text = text)).rules.map { it.decision }

	@ParameterizedTest
	@EnumSource
	fun `walking all pages gives every rule once, in order`(sort: RuleSort) {
		val run = run()
		many(run)

		val pages = walk(run, RuleQuery(sort))

		pages.dropLast(1).forEach { it shouldHaveSize PAGE }
		val rules = pages.flatten()
		rules.map { it.decision } shouldContainExactlyInAnyOrder (1..MANY).map { "d$it" }
		if (sort == RuleSort.COVERAGE) {
			rules.map { it.support } shouldBe rules.map { it.support }.sortedDescending()
		} else {
			rules.map { it.decision.drop(1).toInt() % 4 } shouldBe rules.map { it.decision.drop(1).toInt() % 4 }.sorted()
		}
	}

	@Test
	fun `a page that is just full is the last one`() {
		val run = run()
		repeat(PAGE) { rule(run, "d$it", 1, "v") }

		page(run).rules shouldHaveSize PAGE
		page(run).next shouldBe null
	}

	@Test
	fun `rules for one column are listed alone, also page by page`() {
		val run = run()
		many(run)

		val rules = walk(run, RuleQuery(column = 1)).flatten()

		rules.map { it.decisionAttribute }.toSet() shouldBe setOf("b")
		rules shouldHaveSize MANY / 3 + 1
	}

	@Test
	fun `a text is found in the decision and in the conditions, letter by letter`() {
		val run = run()
		rule(run, "100%", 3, "a_b", "x")
		rule(run, "ŻÓŁTY", 2, "50", "axb")
		rule(run, "plain", 1, "it''s \\ here", "")

		found(run, "%") shouldBe listOf("100%")
		found(run, "a_b") shouldBe listOf("100%")
		found(run, "żółty") shouldBe listOf("ŻÓŁTY")
		found(run, "AXB") shouldBe listOf("ŻÓŁTY")
		found(run, "\\ HERE") shouldBe listOf("plain")
		// a text is within one value, not across two
		found(run, "50axb").shouldBeEmpty()
		found(run, "%x").shouldBeEmpty()
	}

	@Test
	fun `a rule comes with its names, and only to its owner`() {
		val run = run()
		rule(run, "y", 7, "red", "")

		page(run).rules shouldBe listOf(Rule("d", listOf(Condition("a", "red"), Condition("b", "")), "y", 7))
		page(run, owner = OwnerId(owner.value + 1)).rules.shouldBeEmpty()
	}

	companion object {
		private const val PAGE = 50
		private const val MANY = 334
		private val COLUMNS = listOf("a", "b", "d")

		@JvmStatic
		@TempDir
		lateinit var directory: Path

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
			registry.add("greedy.uploads.directory") { directory }
		}
	}
}
