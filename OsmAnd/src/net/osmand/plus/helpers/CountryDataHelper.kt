package net.osmand.plus.helpers

import net.osmand.IndexConstants
import net.osmand.PlatformUtil
import net.osmand.map.WorldRegion
import net.osmand.plus.OsmandApplication
import net.osmand.plus.resources.ResourceManager
import net.osmand.plus.settings.backend.preferences.OsmandPreference
import net.osmand.plus.utils.AndroidNetworkUtils
import net.osmand.shared.data.CountryDataFile
import net.osmand.shared.data.CountryDataIndex
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Data with one small file per country on our CDN, downloaded when a map of the country is installed and removed with
 * the last one. Everything else works offline, with [countries].
 *
 * @param url folder with the files on the CDN, empty if this app doesn't have the data
 * @param folder where the files go in the app's own storage
 * @param contentVersion raise it when this version of the app uses something that was added to the files: then it
 *                       checks for newer ones at once instead of at the next regular check
 */
abstract class CountryDataHelper<T : Any>(
	protected val app: OsmandApplication,
	private val url: String,
	folder: String,
	private val checkedTime: OsmandPreference<Long>,
	private val checkedRegions: OsmandPreference<String>,
	private val contentVersion: Int = 1
) : ResourceManager.ResourceListener {

	private val executor = Executors.newSingleThreadScheduledExecutor()
	private var scheduledSync: ScheduledFuture<*>? = null
	private val dir = File(app.filesDir, folder)

	@Volatile
	protected var countries: List<T> = emptyList()
		private set

	/** Whether the user wants this data. Without it the files are removed. */
	protected abstract fun isWanted(): Boolean

	/** The content of a file, or null if it's broken or in a format this version doesn't know. */
	protected abstract fun decode(text: String): T?

	private fun isSupported() = url.isNotEmpty()

	protected fun isEnabled() = isSupported() && isWanted()

	/** Called at startup when the maps and the regions are loaded. */
	fun start() {
		if (isSupported()) {
			app.resourceManager.addResourceListener(this)
			scheduleSync(0)
		}
	}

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
					LOG.error("Failed to update the data of $url", e)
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
			checkedRegions.set(key(regions))
			checkedTime.set(System.currentTimeMillis())
		}
		removeOthers(files)
		load()
	}

	/**
	 * Whether the last check was for these countries and recent enough. Countries without data at the last check
	 * are checked again sooner: we add countries one by one, and their data should not wait a month.
	 */
	private fun isUpToDate(regions: Set<String>, index: CountryDataIndex?): Boolean {
		if (index == null) {
			return false // never downloaded, or removed when the user didn't want the data
		}
		val age = System.currentTimeMillis() - checkedTime.get()
		val interval = if (index.covers(regions)) CHECK_INTERVAL_MILLIS else MISSING_CHECK_INTERVAL_MILLIS
		return checkedRegions.get() == key(regions) && age in 0..interval
	}

	private fun key(regions: Set<String>): String {
		val version = if (contentVersion > 1) listOf("v$contentVersion") else emptyList()
		return (regions.sorted() + version).joinToString(",")
	}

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

	private fun readIndex(): CountryDataIndex? {
		val file = File(dir, INDEX_FILE)
		return if (file.exists()) CountryDataIndex.decode(file.readText()) else null
	}

	private fun downloadIndex(): CountryDataIndex? {
		val temp = fetch(INDEX_FILE) ?: return null
		val index = CountryDataIndex.decode(temp.readText())
		if (index == null) {
			LOG.warn("The index of $url can't be read")
			temp.delete()
			return null
		}
		moveInPlace(temp, File(dir, INDEX_FILE))
		return index
	}

	/** Downloads a file unless it's there already. Returns whether the newest version is in place. */
	private fun download(wanted: CountryDataFile): Boolean {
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
		val error = AndroidNetworkUtils.downloadFile(url + name, temp, false, null)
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

	private fun removeOthers(files: List<CountryDataFile>) {
		val keep = files.map { it.file } + INDEX_FILE
		dir.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
	}

	private fun load() {
		countries = dir.listFiles().orEmpty()
			.filter { it.name.endsWith(".json") && it.name != INDEX_FILE }
			.mapNotNull { decode(it.readText()) }
	}

	private fun sha256(file: File): String =
		MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

	companion object {
		private val LOG = PlatformUtil.getLog(CountryDataHelper::class.java)
		private const val INDEX_FILE = "index.json"
		private const val TEMP_EXT = ".part"
		private const val MAP_CLOSED_DELAY_SECONDS = 10L
		private val CHECK_INTERVAL_MILLIS = TimeUnit.DAYS.toMillis(30)
		private val MISSING_CHECK_INTERVAL_MILLIS = TimeUnit.DAYS.toMillis(1)

		// Map files end in the version of the map format, e.g. Belgium_flanders_europe_2.obf
		private val VERSION_SUFFIX = Regex("_\\d+$")
	}
}
