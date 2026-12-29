package net.osmand.plus.routing

import net.osmand.plus.OsmandApplication
import net.osmand.plus.settings.backend.ApplicationMode
import net.osmand.router.GeneralRouter

/**
 * The routing profile of an app profile with the rider's own options, to ask which roads it allows without calculating
 * a route. It is built again when the options change.
 *
 * @param ignoredParams options that are left out, as if the rider had switched them off
 */
class ProfileRouterCache(
	private val app: OsmandApplication,
	private val ignoredParams: Set<String> = emptySet()
) {

	private var router: GeneralRouter? = null
	private var routerMode: ApplicationMode? = null
	private var routerParams: Map<String, String>? = null

	fun getRouter(mode: ApplicationMode): GeneralRouter? {
		val builder = app.getRoutingConfigForMode(mode)
		val base = builder.getRouter(getProfileName(mode)) ?: app.getRouter(builder, mode) ?: return null
		val params = RouteProvider.getRoutingParameterValues(app.settings, mode, base) - ignoredParams
		if (router == null || mode != routerMode || params != routerParams) {
			router = base.build(params)
			routerMode = mode
			routerParams = params
		}
		return router
	}

	companion object {
		/** The name of its profile in routing.xml, e.g. "speed_pedelec". */
		fun getProfileName(mode: ApplicationMode): String? {
			val derived = mode.derivedProfile
			return if (derived == null || derived == "default") mode.routingProfile else derived
		}
	}
}
