package net.osmand.shared

import net.osmand.shared.sendto.KnownPhones
import net.osmand.shared.sendto.PairedPhone
import net.osmand.shared.sendto.ReceivedPlaces
import net.osmand.shared.sendto.RegisteredPhone
import net.osmand.shared.sendto.SendTarget
import net.osmand.shared.sendto.SentPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SendToTest {

	private fun place(id: String = "0123456789abcdef", time: Long = 1000) =
		SentPlace.create(id, 50.8467, 4.3525, "Grand-Place", "1000 Brussels", "Nexus 5X", time)

	private fun decode(json: String) = SentPlace.decode(json.encodeToByteArray())

	@Test
	fun placeSurvivesTheTrip() {
		assertEquals(place(), SentPlace.decode(place().encode().encodeToByteArray()))
		val accents = place().copy(name = "Café «Été» 🚲")
		assertEquals(accents, SentPlace.decode(accents.encode().encodeToByteArray()))
	}

	@Test
	fun ignoresFieldsOfNewerVersions() {
		assertEquals("Grand-Place", decode(place().encode().dropLast(1) + ",\"color\":\"red\"}")?.name)
	}

	@Test
	fun refusesWhatIsNoPlace() {
		assertNull(decode(""))
		assertNull(decode("{"))
		assertNull(decode("[]"))
		assertNull(decode("{\"id\":\"0123456789abcdef\"}"))
		assertNull(decode(place().copy(type = "track").encode()))
		assertNull(decode(place().copy(latitude = 90.5).encode()))
		assertNull(decode(place().copy(longitude = -181.0).encode()))
		assertNull(decode(place().encode().replace("50.8467", "NaN")))
		assertNull(decode(place().encode().replace("50.8467", "\"NaN\"")))
		assertNull(SentPlace.decode(byteArrayOf(-1, -2, 0, 5)))
	}

	@Test
	fun refusesIdsThatAreNoFileName() {
		for (id in listOf("", "short", "../../../secret", "a/b/c/d/e/f", "0123456789.json", "x".repeat(65))) {
			assertNull(decode(place(id).encode()), id)
		}
	}

	@Test
	fun refusesHugeMessages() {
		assertNull(decode(place().copy(name = "x".repeat(SentPlace.MAX_SIZE_BYTES)).encode()))
	}

	@Test
	fun keepsTextsToOneShortLine() {
		val place = decode(place().copy(name = " Main\nstreet \t 5\u0000 ", address = "y".repeat(1000)).encode())
		assertEquals("Main street 5", place?.name)
		assertEquals(200, place?.address?.length)
	}

	@Test
	fun leavesOutAnAddressThatRepeatsTheName() {
		assertEquals("", SentPlace.create("0123456789abcdef", 1.0, 2.0, "Main street 5", "Main street 5 ", "A", 0).address)
	}

	@Test
	fun showsAPlaceOnce() {
		val first = ReceivedPlaces().add(place())
		assertSame(first, first.add(place()))
		val answered = first.answer(place().id)
		assertTrue(answered.waiting.isEmpty())
		assertSame(answered, answered.add(place()))
	}

	@Test
	fun keepsPlacesInOrderAndForgetsOldOnes() {
		var places = ReceivedPlaces()
		for (i in 100 until 300) {
			places = places.add(place("message-$i"))
		}
		assertEquals(ReceivedPlaces.MAX_WAITING, places.waiting.size)
		assertEquals("message-299", places.waiting.last().id)
		assertEquals(ReceivedPlaces.MAX_SEEN, places.seen.size)

		val now = 1000 + SentPlace.MAX_AGE_MS
		val mixed = ReceivedPlaces().add(place("message-old", 999)).add(place("message-new", 1000))
		assertEquals(listOf("message-new"), mixed.withoutExpired(now).waiting.map { it.id })
		// a clock that is behind doesn't matter
		assertFalse(place(time = now + 5000).isExpired(now))
	}

	@Test
	fun phoneIdIsTheSameForEveryApp() {
		val id = RegisteredPhone.createId("POCO F1", "Xiaomi", "POCO F1")
		assertEquals("poco-f1-b51b677f2b6779c4", id)
		assertNotEquals(id, RegisteredPhone.createId("POCO F1 bike", "Xiaomi", "POCO F1"))
		assertNotEquals(id, RegisteredPhone.createId("POCO F1", "Xiaomi", "POCO F2"))
	}

	@Test
	fun phoneIdIsAFileName() {
		for (name in listOf("../..", "Ward's phone / ünï", "电话", "", "x".repeat(300))) {
			val phone = RegisteredPhone(RegisteredPhone.createId(name, "a", "b"), "name", "be.velopilot.app")
			assertTrue(Regex("[a-z0-9-]+\\.be\\.velopilot\\.app\\.json").matches(phone.fileName()), phone.fileName())
			assertEquals(phone, RegisteredPhone.decode(phone.encode().encodeToByteArray()))
		}
		assertNull(RegisteredPhone.decode("{\"phoneId\":\"../x\",\"name\":\"x\"}".encodeToByteArray()))
		assertNull(RegisteredPhone.decode("{\"phoneId\":\"x\",\"name\":\" \"}".encodeToByteArray()))
	}

	private val poco = RegisteredPhone("poco-1", "POCO F1", "be.velopilot.app")
	private val nexus = RegisteredPhone("nexus-2", "Nexus 5X", "be.velopilot.app")

	private fun merge(
		paired: List<PairedPhone>, registered: List<RegisteredPhone>, known: KnownPhones = KnownPhones()
	) = SendTarget.merge(paired, registered, known, nexus.phoneId)

	@Test
	fun listsAPhoneWithSeveralAppsOnce() {
		val registered = listOf(poco, poco.copy(app = "be.velopilot.beta"), poco.copy(app = "be.velopilot.dev"), nexus)
		assertEquals(listOf(SendTarget("POCO F1", null, "poco-1")), merge(emptyList(), registered))
	}

	@Test
	fun recognizesAPairedPhoneByName() {
		val paired = listOf(PairedPhone("AA", "poco f1 "))
		assertEquals(listOf(SendTarget("poco f1 ", "AA", "poco-1")), merge(paired, listOf(poco, nexus)))
	}

	@Test
	fun recognizesAPairedPhoneByAnEarlierMessage() {
		val paired = listOf(PairedPhone("AA", "Bike phone"), PairedPhone("BB", "POCO F1"))
		val known = KnownPhones(mapOf("AA" to "poco-1"))
		assertEquals(
			listOf(SendTarget("Bike phone", "AA", "poco-1"), SendTarget("POCO F1", "BB", null)),
			merge(paired, listOf(poco), known)
		)
	}

	@Test
	fun knownIdBeatsTheName() {
		// BB calls itself POCO F1 but is another phone, which isn't in the sync folder
		val known = KnownPhones(mapOf("BB" to "other-3"))
		assertEquals(
			listOf(SendTarget("POCO F1", "BB", null), SendTarget("POCO F1", null, "poco-1")),
			merge(listOf(PairedPhone("BB", "POCO F1")), listOf(poco), known)
		)
	}

	@Test
	fun lastUsedPhoneComesFirst() {
		val paired = listOf(PairedPhone("AA", "Alpha"), PairedPhone("BB", "Beta"))
		assertEquals(listOf("Alpha", "Beta", "POCO F1"), merge(paired, listOf(poco)).map { it.name })
		assertEquals(
			listOf("Beta", "Alpha", "POCO F1"),
			merge(paired, listOf(poco), KnownPhones(lastUsed = "BB")).map { it.name })
		assertEquals(
			listOf("POCO F1", "Alpha", "Beta"),
			merge(paired, listOf(poco), KnownPhones(lastUsed = "poco-1")).map { it.name })
	}
}
