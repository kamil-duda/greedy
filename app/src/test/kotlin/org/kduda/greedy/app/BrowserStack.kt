package org.kduda.greedy.app

import com.microsoft.playwright.Browser.NewContextOptions
import com.microsoft.playwright.BrowserType.ConnectOptions
import com.microsoft.playwright.Page
import com.microsoft.playwright.Playwright
import com.microsoft.playwright.options.Cookie
import io.kotest.matchers.collections.shouldBeEmpty
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.images.builder.ImageFromDockerfile
import java.time.Duration

/**
 * A real browser for the tests: Chromium in a container, one per JVM, started on first use. It reaches the app through
 * the connection from this JVM, under the name `localhost`, as a person's browser does. Testcontainers removes the
 * container when the JVM exits.
 */
object BrowserStack {
	/** Of the library, which the container's must equal. */
	private val version = checkNotNull(System.getProperty("greedy.playwright")) { "run it through Gradle" }

	private const val PORT = 3000

	/** Which of the fonts in the image stand for the system's own. */
	private val FONTS =
		mapOf(
			"system-ui" to "Liberation Sans",
			"sans-serif" to "Liberation Sans",
			"serif" to "Liberation Serif",
			"monospace" to "Liberation Mono",
		).entries.joinToString("", "<fontconfig>", "</fontconfig>") { (name, font) ->
			"<match target=\"pattern\"><test name=\"family\"><string>$name</string></test>" +
				"<edit name=\"family\" mode=\"assign\" binding=\"strong\"><string>$font</string></edit></match>"
		}

	/** Microsoft's image has the browsers but not the server that drives them. Built once per version and kept. */
	private val image by lazy {
		ImageFromDockerfile("greedy-browser:$version-test", false).withDockerfileFromBuilder {
			it
				.from("mcr.microsoft.com/playwright:v$version-noble")
				.run("npm install --global --ignore-scripts playwright@$version")
				// its first choice for any text is a Chinese font without Polish letters, which no user's computer does
				.run("echo '$FONTS' > /etc/fonts/local.conf")
				.user("pwuser")
				.workDir("/home/pwuser")
				.cmd("playwright", "run-server", "--port", "$PORT", "--host", "0.0.0.0")
				.build()
		}
	}

	private val server by lazy {
		GenericContainer(image)
			.withExposedPorts(PORT)
			.waitingFor(Wait.forLogMessage(".*Listening on.*\\n", 1).withStartupTimeout(Duration.ofMinutes(2)))
			.apply { start() }
	}

	private val chromium by lazy {
		// the library would otherwise install browsers on this machine
		val options = Playwright.CreateOptions().setEnv(mapOf("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD" to "1"))
		Playwright.create(options).chromium().connect(
			"ws://${server.host}:${server.getMappedPort(PORT)}/",
			ConnectOptions().setExposeNetwork("<loopback>"),
		)
	}

	/**
	 * Opens an empty page for the app at [port], in a browser of its own, where [user] is signed in unless null. Fails
	 * if the page reported an error, which a violation of the security policy is too, other than the [expected] ones.
	 */
	fun <T> page(
		port: Int,
		user: TestUser? = null,
		options: NewContextOptions = NewContextOptions(),
		expected: Regex? = null,
		look: (Page) -> T,
	): T =
		chromium.newContext(options.setBaseURL("http://localhost:$port")).use { context ->
			if (user != null) {
				val session = checkNotNull(Browser(port).signIn(user).session)
				context.addCookies(listOf(Cookie("greedy-session", session).setDomain("localhost").setPath("/")))
			}
			val problems = mutableListOf<String>()
			context.onConsoleMessage { if (it.type() == "error") problems += it.text() }
			context.onWebError { problems += it.error() }
			val result =
				runCatching { look(context.newPage()) }
					.onFailure { if (problems.isNotEmpty()) it.addSuppressed(AssertionError("the page reported $problems")) }
					.getOrThrow()
			problems.filterNot { expected != null && expected in it }.shouldBeEmpty()
			result
		}
}
