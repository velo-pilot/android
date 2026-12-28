package net.osmand.plus.profiles.data;

import net.osmand.plus.R;

import java.util.ArrayList;
import java.util.List;

public enum RoutingProfilesResources {
	DIRECT_TO_MODE(R.string.routing_profile_direct_to, R.drawable.ic_action_navigation_type_direct_to),
	STRAIGHT_LINE_MODE(R.string.routing_profile_straightline, R.drawable.ic_action_split_interval),
	BROUTER_MODE(R.string.routing_profile_broutrer, R.drawable.ic_action_split_interval),
	CAR(R.string.rendering_value_car_name, R.drawable.ic_action_car_dark),
	PEDESTRIAN(R.string.rendering_value_pedestrian_name, R.drawable.ic_action_pedestrian_dark),
	BICYCLE(R.string.rendering_value_bicycle_name, R.drawable.ic_action_bicycle_dark),
	SKI(R.string.routing_profile_ski, R.drawable.ic_action_skiing),
	PUBLIC_TRANSPORT(R.string.app_mode_public_transport, R.drawable.ic_action_bus_dark),
	BOAT(R.string.app_mode_boat, R.drawable.ic_action_sail_boat_dark),
	HORSEBACKRIDING(R.string.horseback_riding, R.drawable.ic_action_horse),
	GEOCODING(R.string.routing_profile_geocoding, R.drawable.ic_action_world_globe),
	MOPED(R.string.app_mode_moped, R.drawable.ic_action_motor_scooter),
	E_BIKE(R.string.app_mode_e_bike, R.drawable.ic_action_electric_bike),
	SPEED_PEDELEC(R.string.app_mode_speed_pedelec, R.drawable.ic_action_speed_pedelec),
	CARGO_BIKE(R.string.app_mode_cargo_bike, R.drawable.ic_action_cargo_bike),
	ROAD_BIKE(R.string.app_mode_road_bike, R.drawable.ic_action_road_bike),
	MOUNTAIN_BIKE(R.string.app_mode_mountain_bike, R.drawable.ic_action_mountain_bike),
	VELOMOBILE(R.string.app_mode_velomobile, R.drawable.ic_action_velomobile),
	TRIKE(R.string.app_mode_trike, R.drawable.ic_action_trike),
	E_SCOOTER_20(R.string.app_mode_e_scooter_20, R.drawable.ic_action_scooter),
	E_SCOOTER(R.string.app_mode_e_scooter, R.drawable.ic_action_scooter),
	TRAIN(R.string.app_mode_train, R.drawable.ic_action_train);

	int stringRes;
	int iconRes;

	RoutingProfilesResources(int stringRes, int iconRes) {
		this.stringRes = stringRes;
		this.iconRes = iconRes;
	}

	public int getStringRes() {
		return stringRes;
	}

	public int getIconRes() {
		return iconRes;
	}

	private static final List<String> rpValues = new ArrayList<>();

	static {
		for (RoutingProfilesResources rpr : values()) {
			rpValues.add(rpr.name());
		}
	}

	public static boolean isRpValue(String value) {
		return rpValues.contains(value);
	}
}
