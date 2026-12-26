package org.kduda.greedy.app.export

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.kduda.greedy.app.TestUsers
import org.kduda.greedy.app.datasets.Dataset
import org.kduda.greedy.app.datasets.DatasetStore
import org.kduda.greedy.app.domain.RunId
import org.kduda.greedy.testing.containers.TestStack
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/**
 * The order of downloaded rules (registry #3): decision attribute as in the file, then decision, then conditions; text
 * by code point, although the database's own collation sorts `a` before `B`.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ExportOrderIT {
	@Autowired
	private lateinit var exports: ExportService

	@Autowired
	private lateinit var store: DatasetStore

	@Autowired
	private lateinit var jdbc: JdbcTemplate

	private val owner by lazy { TestUsers.create(jdbc, "order") }

	// Columns whose names sort differently from their positions
	private val dataset: Dataset by lazy {
		store.find(owner, store.store(owner, "order.csv", "z,m,a\n1,2,3\n".byteInputStream()))!!
	}

	@Test
	fun `decisions are in code point order`() {
		val decisions = listOf("", "10", "9", "Z", "a", "ą", "\uFFFF", "😀")

		downloaded(decisions.map { rule("a", it, "z" to "1") }) shouldBe
			decisions.joinToString("") { "(z=1)=>(a=${it.ifEmpty { "null" }}[1]) 1\n" }
	}

	@Test
	fun `decision attributes and conditions are in the order of the columns`() {
		val rules =
			listOf(
				rule("z", "y", "m" to "9"),
				rule("a", "x", "m" to "9"),
				rule("a", "y", "z" to "b"),
				rule("a", "y", "z" to "b", "m" to "a"),
				rule("a", "y", "z" to "b", "m" to "ą"),
				rule("a", "y", "z" to "c"),
				rule("a", "y", "m" to "a"),
			)

		downloaded(rules) shouldBe
			"(m=9)=>(z=y[1]) 1\n(m=9)=>(a=x[1]) 1\n(z=b)=>(a=y[1]) 1\n(z=c)=>(a=y[1]) 1\n" +
			"(z=b)&(m=a)=>(a=y[1]) 1\n(z=b)&(m=ą)=>(a=y[1]) 1\n(m=a)=>(a=y[1]) 1\n"
	}

	@Test
	fun `values far longer than an index entry are stored and downloaded`() {
		val random = Random(3)

		fun long() = String(CharArray(LONG) { ('!'..'~').random(random) })
		val rule = rule("a", long(), "z" to long())

		downloaded(listOf(rule)) shouldBe "(z=${rule.conditions.single().value})=>(a=${rule.decision}[1]) 1\n"
	}

	private fun rule(
		attribute: String,
		decision: String,
		vararg conditions: Pair<String, String>,
	) = Rule(attribute, conditions.map { (name, value) -> Condition(name, value) }, decision, 1)

	/** The `.rul` file of a run with [rules], stored in random order. */
	private fun downloaded(rules: List<Rule>): String {
		val run: RunId = StoredRules().use { it.run(dataset, "is", "m", rules.shuffled(Random(2))) }
		return ByteArrayOutputStream()
			.also(exports.download(owner, run, RuleFormat.RSES_RULES_ONLY).writeTo)
			.toString(Charsets.UTF_8)
	}

	companion object {
		private const val LONG = 10_000

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			TestStack.appProperties().forEach { (key, value) -> registry.add(key) { value } }
		}
	}
}
