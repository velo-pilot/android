package net.osmand.webdav;

import java.util.Locale;

/**
 * Server addresses as people type them.
 */
public class WebDavAddress {

	private static final String HTTP = "http://";
	private static final String HTTPS = "https://";

	private WebDavAddress() {
	}

	/** True if the address says itself whether to use http or https. */
	public static boolean hasScheme(String address) {
		return address.contains("://");
	}

	/**
	 * Adds https:// to an address without a scheme: "cloud.example.com" is enough.
	 * Returns null for an empty address or one that is no web address.
	 */
	public static String withScheme(String address) {
		String text = address.trim();
		if (!hasScheme(text)) {
			while (text.startsWith("/")) {
				text = text.substring(1);
			}
			return text.isEmpty() ? null : HTTPS + text;
		}
		// keyboards like to start with a capital
		String lowerCase = text.toLowerCase(Locale.ROOT);
		for (String scheme : new String[] {HTTP, HTTPS}) {
			if (lowerCase.startsWith(scheme) && text.length() > scheme.length()) {
				return scheme + text.substring(scheme.length());
			}
		}
		return null;
	}
}
