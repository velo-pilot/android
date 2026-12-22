package net.osmand.plus.stations

import net.osmand.IndexConstants
import net.osmand.PlatformUtil
import net.osmand.map.WorldRegion
import net.osmand.plus.BuildConfig
import net.osmand.plus.OsmandApplication
import net.osmand.plus.resources.ResourceManager
import net.osmand.plus.utils.AndroidNetworkUtils
import net.osmand.shared.transport.StationAccess
import net.osmand.shared.transport.StationAccessData
import net.osmand.shared.transport.StationAccessFile
import net.osmand.shared.transport.StationAccessIndex
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * At which railway stations you can roll a bike onto the train. The data is one small file per country on our
 * CDN, downloaded when a map of the country is installed and removed with the last one. Everything else works
 * offline: the map context menu of a station reads the downloaded file.
 */
class StationAccessHelper(private val app: OsmandApplication) : ResourceManager.ResourceListener {

	/** A station and the names of the sources to credit. */
	class Result(val station: StationAccess, val credits: List<String>)

	private val executor = Executors.newSingleThreadScheduledExecutor()
	private var scheduledSync: ScheduledFuture<*>? = null
	private val dir = File(app.filesDir, "stations")

	@Volatile
	private var countries: List<StationAccessData> = emptyList()

	/** Called at startup when the maps and the regions are loaded. */
	fun start() {
		if (isSupported()) {
			app.resourceManager.addResourceListener(this)
			scheduleSync(0)
		}
	}

	fun findStation(lat: Double, lon: Double): Result? {
		if (!isEnabled()) {
			return null
		}
		return countries.firstNotNullOfOrNull { data ->
			data.findStation(lat, lon)?.let { station -> Result(station, data.credits.map { it.name }) }
		}
	}

	private fun isEnabled() = isSupported() && app.settings.STATION_ACCESS_DOWNLOAD.get()

	override fun onMapsIndexed() = scheduleSync(0)

	// Also called just before a map is replaced by a newer version, so wait until that is done
	override fun onMapClosed(fileName: String) = scheduleSync(MAP_CLOSED_DELAY_SECONDS)

	fun onSettingChanged() = scheduleSync(0)

	@Synchronized
	private fun scheduleSync(delaySeconds: Long) {
		if (isSupported()) {
			scheduledSync?.cancel(false)
			scheduledSync = executor.schedule({
				try {
					sync()
				} catch (e: Exception) {
					LOG.error("Failed to update the station data", e)
				}
			}, delaySeconds, TimeUnit.SECONDS)
		}
	}

	private fun sync() {
		if (!isEnabled()) {
			countries = emptyList()
			dir.deleteRecursively()
			return
		}
		val regions = getInstalledCountries()
		var index = readIndex()
		removeOthers(index?.filesFor(regions).orEmpty())
		load()

		if (regions.isEmpty() || isUpToDate(regions, index)) {
			return
		}
		if (!app.settings.isInternetConnectionAvailable(true)) {
			return // the next start tries again
		}
		index = downloadIndex() ?: return
		val files = index.filesFor(regions)
		if (files.map { download(it) }.all { it }) {
			app.settings.STATION_ACCESS_CHECKED_REGIONS.set(key(regions))
			app.settings.STATION_ACCESS_CHECKED_TIME.set(System.currentTimeMillis())
		}
		removeOthers(files)
		load()
	}

	/**
	 * Whether the last check was for these countries and recent enough. Countries without data at the last check
	 * are checked again sooner: we add countries one by one, and their data should not wait a month.
	 */
	private fun isUpToDate(regions: Set<String>, index: StationAccessIndex?): Boolean {
		val age = System.currentTimeMillis() - app.settings.STATION_ACCESS_CHECKED_TIME.get()
		val interval = if (index?.covers(regions) == true) CHECK_INTERVAL_MILLIS else MISSING_CHECK_INTERVAL_MILLIS
		return app.settings.STATION_ACCESS_CHECKED_REGIONS.get() == key(regions) && age in 0..interval
	}

	private fun key(regions: Set<String>) = regions.sorted().joinToString(",")

	/** Ids of the countries that have a map or a roads-only map installed, e.g. "europe_belgium". */
	private fun getInstalledCountries(): Set<String> =
		app.resourceManager.indexFileNames.keys
			.filter { isCountryMap(it) }
			.mapNotNull { fileName ->
				val downloadName = VERSION_SUFFIX.replace(WorldRegion.getRegionDownloadName(fileName), "")
				app.regions.getCountryRegionDataByDownloadName(downloadName)?.regionId
			}
			.toSet()

	private fun isCountryMap(fileName: String): Boolean {
		val name = fileName.removeSuffix(IndexConstants.BINARY_MAP_INDEX_EXT).removeSuffix(".road")
		return fileName.endsWith(IndexConstants.BINARY_MAP_INDEX_EXT) && '.' !in name
	}

	private fun readIndex(): StationAccessIndex? {
		val file = File(dir, INDEX_FILE)
		return if (file.exists()) StationAccessIndex.decode(file.readText()) else null
	}

	private fun downloadIndex(): StationAccessIndex? {
		val temp = fetch(INDEX_FILE) ?: return null
		val index = StationAccessIndex.decode(temp.readText())
		if (index == null) {
			LOG.warn("Station index can't be read")
			temp.delete()
			return null
		}
		moveInPlace(temp, File(dir, INDEX_FILE))
		return index
	}

	/** Downloads a file unless it's there already. Returns whether the newest version is in place. */
	private fun download(wanted: StationAccessFile): Boolean {
		val file = File(dir, wanted.file)
		if (file.exists() && sha256(file) == wanted.sha256) {
			return true
		}
		val temp = fetch(wanted.file) ?: return false
		if (sha256(temp) != wanted.sha256) {
			LOG.warn("${wanted.file} is damaged or newer than the index")
			temp.delete()
			return false
		}
		moveInPlace(temp, file)
		return true
	}

	private fun fetch(name: String): File? {
		val temp = File(dir, name + TEMP_EXT)
		temp.delete()
		val error = AndroidNetworkUtils.downloadFile(BuildConfig.STATION_ACCESS_URL + name, temp, false, null)
		if (error != null || !temp.exists()) {
			LOG.warn("Could not download $name: $error")
			temp.delete()
			return null
		}
		return temp
	}

	private fun moveInPlace(temp: File, file: File) {
		if (!temp.renameTo(file)) {
			throw IOException("Could not rename $temp")
		}
	}

	private fun removeOthers(files: List<StationAccessFile>) {
		val keep = files.map { it.file } + INDEX_FILE
		dir.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
	}

	private fun load() {
		countries = dir.listFiles().orEmpty()
			.filter { it.name.endsWith(".json") && it.name != INDEX_FILE }
			.mapNotNull { StationAccessData.decode(it.readText()) }
	}

	private fun sha256(file: File): String =
		MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

	companion object {
		private val LOG = PlatformUtil.getLog(StationAccessHelper::class.java)
		private const val INDEX_FILE = "index.json"
		private const val TEMP_EXT = ".part"
		private const val MAP_CLOSED_DELAY_SECONDS = 10L
		private val CHECK_INTERVAL_MILLIS = TimeUnit.DAYS.toMillis(30)
		private val MISSING_CHECK_INTERVAL_MILLIS = TimeUnit.DAYS.toMillis(1)

		// Map files end in the version of the map format, e.g. Belgium_flanders_europe_2.obf
		private val VERSION_SUFFIX = Regex("_\\d+$")

		@JvmStatic
		fun isSupported(): Boolean = BuildConfig.STATION_ACCESS_URL.isNotEmpty()
	}
}
