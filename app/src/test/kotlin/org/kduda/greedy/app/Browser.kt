package org.kduda.greedy.app

import java.net.CookieManager
import java.net.CookiePolicy
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets.UTF_8

/** An answer of the app. */
class Page(
	private val response: HttpResponse<ByteArray>,
) {
	val status: Int = response.statusCode()
	val bytes: ByteArray = response.body()
	val body: String =
		bytes.toString(header("Content-Type")?.let(CHARSET::find)?.let { charset(it.groupValues[1]) } ?: UTF_8)

	/** The page without its CSRF tokens, which are different every time. */
	val text: String get() = body.replace(CSRF, "")

	/** Where a redirect leads, without the host. */
	val location: String? =
		header("Location")?.let(URI::create)?.let {
			it.rawPath +
				(it.rawQuery?.let { query -> "?$query" } ?: "")
		}

	fun header(name: String): String? = response.headers().firstValue(name).orElse(null)

	private companion object {
		val CHARSET = Regex("charset=([^;]+)")
		val CSRF = Regex("(content|value)=\"[A-Za-z0-9_-]{60,}={0,2}\"")
	}
}

/**
 * A browser with the app at [port] open: it keeps cookies, sends the CSRF token of the last page with every form, and
 * shows redirects instead of following them.
 */
class Browser(
	val port: Int,
	/** What the browser is set to, as in `Accept-Language`. */
	private val languages: String = "en",
) {
	private val cookies = CookieManager(null, CookiePolicy.ACCEPT_ALL)
	private val http = HttpClient.newBuilder().cookieHandler(cookies).build()

	/** The token of the last page that had one. */
	var token = "none yet"

	/** The id of the session, or null. */
	val session: String? get() =
		cookies.cookieStore.cookies
			.firstOrNull { it.name == "greedy-session" }
			?.value

	fun get(path: String): Page {
		val page = Page(send(page(path).GET(), HttpResponse.BodyHandlers.ofByteArray()))
		TOKEN.find(page.body)?.let { token = it.groupValues[1] }
		return page
	}

	/** Sends a form with the token of the last page. */
	fun post(
		path: String,
		vararg fields: Pair<String, String>,
	): Page {
		val form =
			(fields.toList() + ("_csrf" to token)).joinToString(
				"&",
			) { (name, value) -> "$name=${URLEncoder.encode(value, UTF_8)}" }
		val request = page(path).header("Content-Type", "application/x-www-form-urlencoded")
		return Page(send(request.POST(HttpRequest.BodyPublishers.ofString(form)), HttpResponse.BodyHandlers.ofByteArray()))
	}

	/** Opens the login page and sends the form; returns the answer. */
	fun signIn(
		username: String,
		password: String,
	): Page {
		get("/login")
		val answer = post("/login", "username" to username, "password" to password)
		// a login makes a new token, and any page has it
		if (answer.location != "/login?failed") get("/")
		return answer
	}

	fun signIn(user: TestUser): Browser =
		apply {
			check(signIn(user.username, user.password).location == "/") { "not signed in" }
		}

	/** As if the browser were closed and opened again. */
	fun forgetSession() = cookies.cookieStore.removeAll()

	fun request(path: String): HttpRequest.Builder =
		HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).header("Accept-Language", languages)

	private fun page(path: String) = request(path).header("Accept", "text/html")

	fun <T> send(
		request: HttpRequest.Builder,
		body: HttpResponse.BodyHandler<T>,
	): HttpResponse<T> = http.send(request.build(), body)

	private companion object {
		val TOKEN = Regex("""<meta name="csrf-token" content="([^"]+)">""")
	}
}
