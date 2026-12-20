package net.osmand.plus.settings.backend.backup.items;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import net.osmand.IProgress;
import net.osmand.plus.OsmandApplication;
import net.osmand.plus.R;
import net.osmand.plus.bikes.BikeHelper;
import net.osmand.plus.settings.backend.backup.SettingsItemReader;
import net.osmand.plus.settings.backend.backup.SettingsItemType;
import net.osmand.plus.settings.backend.backup.SettingsItemWriter;
import net.osmand.shared.vehicle.battery.BikeGarage;
import net.osmand.util.Algorithms;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * The user's bikes and batteries (see {@link BikeHelper}), synced and exported as one JSON file.
 * Conflicts between devices are merged per bike, see BikesBackupMerger.
 */
public class BikeGarageSettingsItem extends SettingsItem {

	public static final String NAME = "bikes";

	@NonNull
	private BikeGarage garage;

	public BikeGarageSettingsItem(@NonNull OsmandApplication app) {
		this(app, new BikeHelper(app).getGarage());
	}

	public BikeGarageSettingsItem(@NonNull OsmandApplication app, @NonNull BikeGarage garage) {
		super(app);
		this.garage = garage;
	}

	public BikeGarageSettingsItem(@NonNull OsmandApplication app, @NonNull JSONObject json) throws JSONException {
		super(app, json);
		if (garage == null) {
			garage = new BikeGarage();
		}
	}

	@NonNull
	public BikeGarage getGarage() {
		return garage;
	}

	@NonNull
	@Override
	public SettingsItemType getType() {
		return SettingsItemType.BIKES;
	}

	@NonNull
	@Override
	public String getName() {
		return NAME;
	}

	@NonNull
	@Override
	public String getPublicName(@NonNull Context ctx) {
		return ctx.getString(R.string.bikes);
	}

	@NonNull
	@Override
	public String getDefaultFileExtension() {
		return ".json";
	}

	@Override
	public long getLocalModifiedTime() {
		return new BikeHelper(app).getGarageEditTime();
	}

	@Override
	public void setLocalModifiedTime(long lastModifiedTime) {
		app.getSettings().BIKE_GARAGE_EDIT_TIME.set(lastModifiedTime);
	}

	@Override
	public long getEstimatedSize() {
		return garage.encode().length();
	}

	@Override
	public boolean exists() {
		return !new BikeHelper(app).getGarage().getBikes().isEmpty();
	}

	/**
	 * A sync download replaces the bikes (merging happens before, see BikesBackupMerger). Importing a file
	 * without "replace" adds its bikes to the user's; a bike in both takes the file's version.
	 */
	@Override
	public void apply() {
		BikeHelper helper = new BikeHelper(app);
		BikeGarage result = isShouldReplace()
				? garage
				: BikeGarage.Companion.merge(new BikeGarage(), helper.getGarage(), garage);
		helper.saveSyncedGarage(result);
	}

	@Override
	public void delete() {
		new BikeHelper(app).saveSyncedGarage(new BikeGarage());
	}

	@Nullable
	@Override
	public SettingsItemReader<? extends SettingsItem> getReader() {
		return new SettingsItemReader<>(this) {
			@Override
			public File readFromStream(@NonNull InputStream inputStream, @Nullable File inputFile,
					@Nullable String entryName) throws IOException, IllegalArgumentException {
				String json = Algorithms.readFromInputStream(inputStream, false).toString();
				if (Algorithms.isEmpty(json.trim())) {
					throw new IllegalArgumentException("Json body is empty");
				}
				garage = BikeGarage.Companion.decode(json);
				return null;
			}
		};
	}

	@Nullable
	@Override
	public SettingsItemWriter<? extends SettingsItem> getWriter() {
		return new SettingsItemWriter<>(this) {
			@Override
			public void writeToStream(@NonNull OutputStream outputStream, @Nullable IProgress progress) throws IOException {
				byte[] bytes = garage.encode().getBytes(StandardCharsets.UTF_8);
				if (progress != null) {
					progress.startWork(Math.max(1, bytes.length / 1024));
				}
				outputStream.write(bytes);
				if (progress != null) {
					progress.progress(Math.max(1, bytes.length / 1024));
				}
			}
		};
	}
}
