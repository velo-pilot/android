package net.osmand.webdav;

import net.osmand.PlatformUtil;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.InputStream;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Reads the 207 Multi-Status body of a PROPFIND request (RFC 4918), as Nextcloud, ownCloud, Apache mod_dav,
 * rclone and other WebDAV servers send it. Only the properties the sync needs are read.
 */
public class WebDavMultistatusParser {

	private static final String DAV_NS = "DAV:";

	public static List<WebDavResource> parse(InputStream in) throws IOException, XmlPullParserException {
		XmlPullParser parser = PlatformUtil.newXMLPullParser();
		parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
		parser.setInput(in, null);

		List<WebDavResource> result = new ArrayList<>();
		Response response = null;
		// properties of a propstat count only if its status is 2xx: servers list missing properties as 404
		Response propstat = null;
		StringBuilder text = new StringBuilder();
		int event;
		while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
			if (event == XmlPullParser.START_TAG) {
				text.setLength(0);
				if (!DAV_NS.equals(parser.getNamespace())) {
					continue;
				}
				String name = parser.getName();
				if ("response".equals(name)) {
					response = new Response();
				} else if ("propstat".equals(name) && response != null) {
					propstat = new Response();
				} else if ("collection".equals(name) && propstat != null) {
					propstat.collection = true;
				}
			} else if (event == XmlPullParser.TEXT) {
				text.append(parser.getText());
			} else if (event == XmlPullParser.END_TAG) {
				String value = text.toString().trim();
				text.setLength(0);
				if (!DAV_NS.equals(parser.getNamespace()) || response == null) {
					continue;
				}
				String name = parser.getName();
				switch (name) {
					case "href":
						if (propstat == null) {
							response.href = value;
						}
						break;
					case "status":
						if (propstat != null) {
							propstat.ok = isOk(value);
						}
						break;
					case "getcontentlength":
						if (propstat != null) {
							propstat.size = parseLong(value);
						}
						break;
					case "getlastmodified":
						if (propstat != null) {
							propstat.lastModified = parseHttpDate(value);
						}
						break;
					case "getetag":
						if (propstat != null) {
							propstat.etag = value;
						}
						break;
					case "propstat":
						if (propstat != null && propstat.ok) {
							response.collection |= propstat.collection;
							if (propstat.size >= 0) {
								response.size = propstat.size;
							}
							if (propstat.lastModified > 0) {
								response.lastModified = propstat.lastModified;
							}
							if (propstat.etag != null) {
								response.etag = propstat.etag;
							}
						}
						propstat = null;
						break;
					case "response":
						if (response.href != null) {
							result.add(new WebDavResource(response.href, response.collection,
									Math.max(0, response.size), response.lastModified, response.etag));
						}
						response = null;
						break;
				}
			}
		}
		return result;
	}

	/**
	 * Parses an RFC 1123 date like "Sun, 20 Dec 2026 10:15:30 GMT"; 0 if it can't be read.
	 */
	public static long parseHttpDate(String value) {
		if (value == null || value.isEmpty()) {
			return 0;
		}
		SimpleDateFormat format = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
		format.setTimeZone(TimeZone.getTimeZone("GMT"));
		try {
			Date date = format.parse(value);
			return date != null ? date.getTime() : 0;
		} catch (ParseException e) {
			return 0;
		}
	}

	private static boolean isOk(String status) {
		// "HTTP/1.1 200 OK"
		String[] parts = status.split(" ");
		return parts.length >= 2 && parts[1].startsWith("2");
	}

	private static long parseLong(String value) {
		try {
			return Long.parseLong(value);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static class Response {
		String href;
		boolean ok = true;
		boolean collection;
		long size = -1;
		long lastModified;
		String etag;
	}
}
