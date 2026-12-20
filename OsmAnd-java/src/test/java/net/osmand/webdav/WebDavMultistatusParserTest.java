package net.osmand.webdav;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class WebDavMultistatusParserTest {

	// as Nextcloud answers a Depth 1 PROPFIND, including the 404 propstat for properties a folder lacks
	private static final String NEXTCLOUD = "<?xml version=\"1.0\"?>\n"
			+ "<d:multistatus xmlns:d=\"DAV:\" xmlns:s=\"http://sabredav.org/ns\" xmlns:oc=\"http://owncloud.org/ns\">"
			+ "<d:response><d:href>/remote.php/dav/files/ward/VeloPilot/</d:href>"
			+ "<d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype>"
			+ "<d:getlastmodified>Sun, 20 Dec 2026 10:15:30 GMT</d:getlastmodified><d:getetag>\"abc\"</d:getetag></d:prop>"
			+ "<d:status>HTTP/1.1 200 OK</d:status></d:propstat>"
			+ "<d:propstat><d:prop><d:getcontentlength/></d:prop><d:status>HTTP/1.1 404 Not Found</d:status></d:propstat>"
			+ "</d:response>"
			+ "<d:response><d:href>/remote.php/dav/files/ward/VeloPilot/FILE/tracks/Rit%20naar%20Gent%20%C3%A9.gpx</d:href>"
			+ "<d:propstat><d:prop><d:resourcetype/><d:getcontentlength>2048</d:getcontentlength>"
			+ "<d:getlastmodified>Sun, 20 Dec 2026 10:16:00 GMT</d:getlastmodified><d:getetag>&quot;def&quot;</d:getetag></d:prop>"
			+ "<d:status>HTTP/1.1 200 OK</d:status></d:propstat>"
			+ "</d:response>"
			+ "</d:multistatus>";

	// Apache mod_dav style: default namespace, absolute URLs
	private static final String APACHE = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
			+ "<multistatus xmlns=\"DAV:\"><response><href>https://dav.example.com/sync/BIKES/bikes.json</href>"
			+ "<propstat><prop><getcontentlength>120</getcontentlength>"
			+ "<getlastmodified>Mon, 21 Dec 2026 08:00:00 GMT</getlastmodified><resourcetype/></prop>"
			+ "<status>HTTP/1.1 200 OK</status></propstat></response></multistatus>";

	@Test
	public void parsesNextcloud() throws Exception {
		List<WebDavResource> resources = parse(NEXTCLOUD);
		assertEquals(2, resources.size());

		WebDavResource folder = resources.get(0);
		assertTrue(folder.isCollection());
		assertEquals(0, folder.getSize());
		assertEquals(1797761730000L, folder.getLastModified());

		WebDavResource track = resources.get(1);
		assertFalse(track.isCollection());
		assertEquals("/remote.php/dav/files/ward/VeloPilot/FILE/tracks/Rit%20naar%20Gent%20%C3%A9.gpx", track.getHref());
		assertEquals(2048, track.getSize());
		assertEquals(1797761760000L, track.getLastModified());
		assertEquals("\"def\"", track.getEtag());
	}

	@Test
	public void parsesDefaultNamespace() throws Exception {
		List<WebDavResource> resources = parse(APACHE);
		assertEquals(1, resources.size());
		assertEquals(120, resources.get(0).getSize());
		assertFalse(resources.get(0).isCollection());
	}

	@Test
	public void httpDates() {
		assertEquals(1797761730000L, WebDavMultistatusParser.parseHttpDate("Sun, 20 Dec 2026 10:15:30 GMT"));
		assertEquals(0, WebDavMultistatusParser.parseHttpDate("yesterday"));
		assertEquals(0, WebDavMultistatusParser.parseHttpDate(null));
	}

	private static List<WebDavResource> parse(String xml) throws Exception {
		return WebDavMultistatusParser.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
	}
}
