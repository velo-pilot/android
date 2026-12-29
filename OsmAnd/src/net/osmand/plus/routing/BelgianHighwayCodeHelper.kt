package net.osmand.plus.routing

import net.osmand.data.LatLon
import net.osmand.plus.OsmandApplication
import net.osmand.plus.plugins.PluginsHelper
import net.osmand.plus.plugins.development.OsmandDevelopmentPlugin
import net.osmand.router.BelgianHighwayCode
import net.osmand.router.GeneralRouter
import net.osmand.router.RouteResultPreparation
import net.osmand.shared.routing.GeneralRouterProfile

/** Switches the routing profiles to the new Belgian highway code when it is in force, see [BelgianHighwayCode]. */
object BelgianHighwayCodeHelper {

	/** From 1 January 2028, or earlier with the switch in the development settings. */
	@JvmStatic
	fun isInForce(): Boolean {
		val development = PluginsHelper.getActivePlugin(OsmandDevelopmentPlugin::class.java)
		return BelgianHighwayCode.isInForce(System.currentTimeMillis())
				|| development?.SIMULATE_BELGIAN_CODE_2028?.get() == true
	}

	/** Adds the routing parameter with the new rules to [params] for a route along [points] that falls under them. */
	@JvmStatic
	fun addParameter(router: GeneralRouter, params: MutableMap<String, String>, points: List<LatLon>) {
		if (!router.parameters.containsKey(BelgianHighwayCode.PARAMETER) || !isInForce()) {
			return
		}
		val allowWalking = params.containsKey(RouteResultPreparation.ALLOW_WALKING_WITH_BIKE)
		// Without walking the bicycle rules of routing.xml ride through pedestrian zones already
		if (!allowWalking && router.profile == GeneralRouterProfile.BICYCLE) {
			return
		}
		if (BelgianHighwayCode.appliesTo(points, allowWalking)) {
			params[BelgianHighwayCode.PARAMETER] = "true"
		}
	}
}
