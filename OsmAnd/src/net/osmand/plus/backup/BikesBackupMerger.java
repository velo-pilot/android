package net.osmand.plus.backup;

import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import net.osmand.PlatformUtil;
import net.osmand.plus.OsmandApplication;
import net.osmand.plus.bikes.BikeHelper;
import net.osmand.plus.settings.backend.OsmandSettings;
import net.osmand.plus.settings.backend.backup.exporttype.ExportType;
import net.osmand.plus.settings.backend.backup.items.BikeGarageSettingsItem;
import net.osmand.plus.settings.backend.backup.items.SettingsItem;
import net.osmand.plus.utils.FileUtils;
import net.osmand.shared.vehicle.battery.BikeGarage;
import net.osmand.util.Algorithms;

import org.apache.commons.logging.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;

/**
 * Merges the bikes of two devices that both changed them since the last sync, per bike (see
 * {@link BikeGarage.Companion#merge}), with the garage as last synced as the common base. Instead of a conflict
 * the sync uploads the merged garage, which this device takes over once the upload succeeded.
 */
final class BikesBackupMerger {

	private static final Log LOG = PlatformUtil.getLog(BikesBackupMerger.class);

	private BikesBackupMerger() {
	}

	// Only changes what will be uploaded; the bikes on this device change after a successful upload.
	static void prepareMergeUploads(@NonNull OsmandApplication app, @NonNull BackupHelper backupHelper,
	                                @NonNull BackupInfo info, boolean autoSync) {
		for (Pair<LocalFile, RemoteFile> conflict : new ArrayList<>(info.filesToMerge)) {
			LocalFile localFile = conflict.first;
			RemoteFile remoteFile = conflict.second;
			if (!(localFile.item instanceof BikeGarageSettingsItem) || remoteFile.isDeleted()) {
				continue;
			}
			ExportType exportType = ExportType.findBy(localFile.item);
			if (exportType == null || !backupHelper.getBackupTypePref(exportType, autoSync).get()) {
				continue;
			}
			BikeGarage remote = downloadGarage(app, backupHelper, remoteFile);
			if (remote == null) {
				continue;
			}
			BikeGarage local = new BikeHelper(app).getGarage();
			BikeGarage merged = BikeGarage.Companion.merge(getSyncedGarage(app), local, remote);
			localFile.item = new MergeUploadItem(app, local, merged, localFile.localModifiedTime);
			info.filesToUpload.add(localFile);
			info.filesToMerge.remove(conflict);
		}
	}

	static void onUploadSuccess(@NonNull OsmandApplication app, @NonNull SettingsItem item,
	                            @NonNull String fileName, long uploadTime) {
		// called for the data file and for its info file
		if (uploadTime <= 0 || !fileName.equals(BackupUtils.getItemFileName(item))) {
			return;
		}
		if (item instanceof MergeUploadItem mergeItem) {
			mergeItem.finishUpload(uploadTime);
		} else if (item instanceof BikeGarageSettingsItem bikesItem) {
			saveSyncedGarage(app, bikesItem.getGarage());
		}
	}

	static void onDownloadSuccess(@NonNull OsmandApplication app, @NonNull SettingsItem item) {
		if (item instanceof BikeGarageSettingsItem bikesItem) {
			saveSyncedGarage(app, bikesItem.getGarage());
		}
	}

	@NonNull
	private static BikeGarage getSyncedGarage(@NonNull OsmandApplication app) {
		return BikeGarage.Companion.decode(app.getSettings().BIKE_GARAGE_SYNCED.get());
	}

	private static void saveSyncedGarage(@NonNull OsmandApplication app, @NonNull BikeGarage garage) {
		app.getSettings().BIKE_GARAGE_SYNCED.set(garage.encode());
	}

	@Nullable
	private static BikeGarage downloadGarage(@NonNull OsmandApplication app, @NonNull BackupHelper backupHelper,
	                                         @NonNull RemoteFile remoteFile) {
		File tempFile = null;
		try {
			tempFile = File.createTempFile("bikes-merge-", ".json", FileUtils.getTempDir(app));
			String error = backupHelper.downloadFile(tempFile, remoteFile, null, false);
			if (!Algorithms.isEmpty(error)) {
				LOG.warn("Failed to download bikes for merge: " + error);
				return null;
			}
			try (InputStream in = new FileInputStream(tempFile)) {
				String json = Algorithms.readFromInputStream(in, false).toString();
				return Algorithms.isEmpty(json.trim()) ? null : BikeGarage.Companion.decode(json);
			}
		} catch (IOException | UserNotRegisteredException e) {
			LOG.warn("Failed to download bikes for merge", e);
			return null;
		} finally {
			if (tempFile != null && tempFile.exists() && !tempFile.delete()) {
				LOG.warn("Failed to delete temporary bikes file " + tempFile);
			}
		}
	}

	private static final class MergeUploadItem extends BikeGarageSettingsItem {

		private final BikeGarage localAtMerge;
		private final BikeGarage merged;

		MergeUploadItem(@NonNull OsmandApplication app, @NonNull BikeGarage localAtMerge,
		                @NonNull BikeGarage merged, long localModifiedTime) {
			super(app, merged);
			this.localAtMerge = localAtMerge;
			this.merged = merged;
			setLastModifiedTime(localModifiedTime);
		}

		void finishUpload(long uploadTime) {
			BikeHelper helper = new BikeHelper(app);
			OsmandSettings settings = app.getSettings();
			BikeGarage current = helper.getGarage();
			if (current.equals(localAtMerge)) {
				helper.saveSyncedGarage(merged);
				settings.BIKE_GARAGE_EDIT_TIME.set(uploadTime);
			} else {
				// the bikes changed here during the sync: keep that change on top of the merge, upload it next time
				helper.saveSyncedGarage(BikeGarage.Companion.merge(localAtMerge, current, merged));
				settings.BIKE_GARAGE_EDIT_TIME.set(Math.max(System.currentTimeMillis(), uploadTime + 1));
			}
			saveSyncedGarage(app, merged);
		}
	}
}
