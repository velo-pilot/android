package net.osmand.webdav;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class WebDavSyncLayoutTest {

	private static final List<String> ROOT = WebDavSyncLayout.decodedSegments(
			"https://cloud.example.com/remote.php/dav/files/ward%40home/VeloPilot/");

	@Test
	public void decodesSegments() {
		assertEquals(Arrays.asList("remote.php", "dav", "files", "ward@home", "VeloPilot"), ROOT);
		assertEquals(Arrays.asList("a b", "é+"), WebDavSyncLayout.decodedSegments("/a%20b/%C3%A9+?x=1"));
		assertEquals(Collections.singletonList("100%"), WebDavSyncLayout.decodedSegments("/100%"));
	}

	@Test
	public void relativizes() {
		assertEquals(Arrays.asList("FILE", "tracks", "Rit naar Gent.gpx"), WebDavSyncLayout.relativize(ROOT,
				"/remote.php/dav/files/ward%40home/VeloPilot/FILE/tracks/Rit%20naar%20Gent.gpx"));
		assertEquals(Collections.emptyList(), WebDavSyncLayout.relativize(ROOT,
				"/remote.php/dav/files/ward@home/VeloPilot/"));
		assertNull(WebDavSyncLayout.relativize(ROOT, "/remote.php/dav/files/ward@home/Other/x"));
	}

	@Test
	public void itemPaths() {
		assertEquals(Arrays.asList("FILE", "tracks", "ride.gpx"), WebDavSyncLayout.itemPath("FILE", "/tracks/ride.gpx"));
		assertEquals(Arrays.asList(".deleted", "BIKES", "bikes.json"), WebDavSyncLayout.deletedMarkerPath("BIKES", "bikes.json"));
	}

	@Test
	public void parsesSyncFiles() {
		WebDavSyncLayout.Entry track = WebDavSyncLayout.parse(Arrays.asList("FILE", "tracks", "ride.gpx.info"));
		assertEquals("FILE", track.type);
		assertEquals("tracks/ride.gpx.info", track.name);
		assertFalse(track.deleted);

		WebDavSyncLayout.Entry deleted = WebDavSyncLayout.parse(Arrays.asList(".deleted", "BIKES", "bikes.json"));
		assertEquals("BIKES", deleted.type);
		assertEquals("bikes.json", deleted.name);
		assertTrue(deleted.deleted);

		// stray files in the folder are no sync files
		assertNull(WebDavSyncLayout.parse(Collections.singletonList("readme.txt")));
		assertNull(WebDavSyncLayout.parse(Arrays.asList(".trash", "x")));
	}

	@Test
	public void sentPlacesAreNoSyncFiles() {
		assertEquals(Arrays.asList(".devices", "poco-1.be.velopilot.app.json"),
				WebDavSyncLayout.devicePath("poco-1.be.velopilot.app.json"));
		assertEquals(Arrays.asList(".inbox", "poco-1"), WebDavSyncLayout.inboxPath("poco-1"));
		assertEquals(Arrays.asList(".inbox", "poco-1", "abc.json"), WebDavSyncLayout.messagePath("poco-1", "abc"));

		assertNull(WebDavSyncLayout.parse(WebDavSyncLayout.devicePath("poco-1.be.velopilot.app.json")));
		assertNull(WebDavSyncLayout.parse(WebDavSyncLayout.messagePath("poco-1", "abc")));
	}
}
