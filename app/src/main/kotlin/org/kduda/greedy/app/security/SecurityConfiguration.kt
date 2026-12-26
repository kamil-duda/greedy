package org.kduda.greedy.app.security

import jakarta.servlet.DispatcherType
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.accounts.AccountRepository
import org.kduda.greedy.app.accounts.Role
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter
import org.springframework.security.web.firewall.HttpFirewall
import org.springframework.security.web.firewall.StrictHttpFirewall
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy
import org.springframework.security.web.savedrequest.HttpSessionRequestCache
import org.springframework.security.web.savedrequest.RequestCache
import org.springframework.security.web.util.matcher.DispatcherTypeRequestMatcher

/** Who gets where: nobody anywhere without a login, but to the login page and to the health check. */
@Configuration
@EnableWebSecurity
class SecurityConfiguration {
	/** CSRF tokens (in the session), a new session id at login and the other response headers are Spring's defaults. */
	@Bean
	fun securityFilterChain(
		http: HttpSecurity,
		accounts: AccountRepository,
	): SecurityFilterChain {
		val refusals = Refusals()
		http {
			authorizeHttpRequests {
				// the error page of a request that was refused or failed
				authorize(DispatcherTypeRequestMatcher(DispatcherType.ERROR), permitAll)
				authorize(HttpMethod.GET, Refusals.LOGIN, permitAll)
				authorize(HttpMethod.GET, "/actuator/health", permitAll)
				authorize(HttpMethod.GET, "${AccountFilter.ASSETS}**", permitAll)
				authorize(HttpMethod.POST, AccountFilter.SETTINGS, permitAll)
				authorize("/admin/**", hasRole(Role.ADMIN.name))
				authorize(anyRequest, authenticated)
			}
			addFilterBefore<AnonymousAuthenticationFilter>(AccountFilter(accounts))
			formLogin {
				loginPage = Refusals.LOGIN
				failureUrl = "${Refusals.LOGIN}?failed"
			}
			logout { logoutSuccessUrl = Refusals.LOGIN }
			exceptionHandling {
				authenticationEntryPoint = refusals
				accessDeniedHandler = refusals
			}
			requestCache { requestCache = pageAskedFor() }
			headers {
				contentSecurityPolicy { policyDirectives = CONTENT_SECURITY_POLICY }
				referrerPolicy { policy = ReferrerPolicy.SAME_ORIGIN }
			}
		}
		return http.build()
	}

	/**
	 * Refuses requests made under a host name the app does not go by. Another site could give its own name this
	 * machine's address, and its scripts would then be in the app's origin.
	 */
	@Bean
	fun httpFirewall(properties: GreedyProperties): HttpFirewall {
		val allowed =
			properties.web.allowedHosts
				.map(::hostName)
				.toSet()
		return StrictHttpFirewall().apply { setAllowedHostnames { hostName(it) in allowed } }
	}

	/**
	 * Remembers the page a stranger asked for, to show it after the login: only pages, not what a script asked for or
	 * what a browser asks for by itself, such as an icon.
	 */
	private fun pageAskedFor(): RequestCache =
		HttpSessionRequestCache().apply {
			setRequestMatcher { request ->
				request.method == HttpMethod.GET.name() && !Refusals.isScript(request) &&
					PAGES.any { "${request.requestURI}/".startsWith(it) }
			}
		}

	private fun hostName(host: String) = host.lowercase().removeSurrounding("[", "]")

	private companion object {
		/** What the addresses of pages begin with; the first page itself is where a login leads anyway. */
		val PAGES = listOf("/files/", "/results/", "/help/", "/account/", "/admin/")

		const val CONTENT_SECURITY_POLICY =
			"default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; " +
				"form-action 'self'; base-uri 'none'; frame-ancestors 'none'"
	}
}
