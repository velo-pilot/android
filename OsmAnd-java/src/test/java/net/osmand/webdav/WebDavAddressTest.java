package net.osmand.webdav;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class WebDavAddressTest {

	@Test
	public void addsHttps() {
		assertEquals("https://cloud.example.com", WebDavAddress.withScheme("cloud.example.com"));
		assertEquals("https://cloud.example.com", WebDavAddress.withScheme("  cloud.example.com\n"));
		assertEquals("https://Cloud.example.com/nextcloud/", WebDavAddress.withScheme("Cloud.example.com/nextcloud/"));
		assertEquals("https://cloud.example.com:8443", WebDavAddress.withScheme("cloud.example.com:8443"));
		assertEquals("https://192.168.1.5:8080", WebDavAddress.withScheme("192.168.1.5:8080"));
		assertEquals("https://cloud.example.com", WebDavAddress.withScheme("//cloud.example.com"));
	}

	@Test
	public void keepsTheScheme() {
		assertEquals("https://cloud.example.com", WebDavAddress.withScheme("https://cloud.example.com"));
		assertEquals("http://192.168.1.5", WebDavAddress.withScheme("http://192.168.1.5"));
		assertEquals("https://cloud.example.com", WebDavAddress.withScheme("Https://cloud.example.com"));
		assertEquals("http://nas.local", WebDavAddress.withScheme("HTTP://nas.local"));
	}

	@Test
	public void refusesOtherAddresses() {
		assertNull(WebDavAddress.withScheme(""));
		assertNull(WebDavAddress.withScheme("  "));
		assertNull(WebDavAddress.withScheme("https://"));
		assertNull(WebDavAddress.withScheme("ftp://example.com"));
	}
}
