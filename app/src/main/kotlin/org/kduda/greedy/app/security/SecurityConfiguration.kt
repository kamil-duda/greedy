package org.kduda.greedy.app.security

import jakarta.servlet.DispatcherType
import org.kduda.greedy.app.GreedyProperties
import org.kduda.greedy.app.accounts.AccountRepository
import org.kduda.greedy.app.accounts.Role
import org.kduda.greedy.app.domain.SecurityLog
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.annotation.web.invoke
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter
import org.springframework.security.web.firewall.HttpFirewall
import org.springframework.security.web.firewall.HttpStatusRequestRejectedHandler
import org.springframework.security.web.firewall.RequestRejectedHandler
import org.springframework.security.web.firewall.StrictHttpFirewall
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy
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
		security: SecurityLog,
	): SecurityFilterChain {
		val refusals = Refusals(security)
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
			logout {
				logoutSuccessUrl = Refusals.LOGIN
				addLogoutHandler { _, _, authentication ->
					(authentication?.principal as? SignedIn)?.let { security.signedOut(it.id) }
				}
			}
			exceptionHandling {
				authenticationEntryPoint = refusals
				accessDeniedHandler = refusals
			}
			requestCache { requestCache = PageAskedFor() }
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
	fun httpFirewall(properties: GreedyProperties): HttpFirewall =
		StrictHttpFirewall().apply { setAllowedHostnames { isAllowed(it, properties) } }

	/** Answers what the firewall refuses by 400, as Spring does by itself, and writes it down. */
	@Bean
	fun requestRejectedHandler(
		properties: GreedyProperties,
		security: SecurityLog,
	): RequestRejectedHandler {
		val answer = HttpStatusRequestRejectedHandler()
		return RequestRejectedHandler { request, response, rejection ->
			// the error page of such a request is refused as well, which is no news
			if (request.dispatcherType == DispatcherType.REQUEST) {
				security.refusedAddress(isHostForeign = !isAllowed(request.serverName, properties))
			}
			answer.handle(request, response, rejection)
		}
	}

	private fun isAllowed(
		host: String,
		properties: GreedyProperties,
	) = properties.web.allowedHosts.any { hostName(it) == hostName(host) }

	private fun hostName(host: String) = host.lowercase().removeSurrounding("[", "]")

	private companion object {
		const val CONTENT_SECURITY_POLICY =
			"default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; connect-src 'self'; " +
				"form-action 'self'; base-uri 'none'; frame-ancestors 'none'"
	}
}
