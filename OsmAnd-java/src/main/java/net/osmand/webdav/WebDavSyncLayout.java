package net.osmand.webdav;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Where the sync keeps its files in the WebDAV folder:
 * <pre>
 *   &lt;type&gt;/&lt;name&gt;            the data of a settings item, e.g. FILE/tracks/ride.gpx
 *   &lt;type&gt;/&lt;name&gt;.info       its info file
 *   .deleted/&lt;type&gt;/&lt;name&gt;   an empty marker: the item was deleted on some device
 * </pre>
 * and what "Send to…" keeps next to them, which is no part of the sync ({@link #parse} skips it):
 * <pre>
 *   .devices/&lt;phone&gt;.&lt;app&gt;.json      a phone that places can be sent to
 *   .inbox/&lt;phone&gt;/&lt;message&gt;.json    a place that waits until that phone picks it up
 * </pre>
 * Paths are lists of decoded segments; encoding them for a URL is left to the HTTP client.
 */
public class WebDavSyncLayout {

	public static final String DELETED_DIR = ".deleted";
	public static final String DEVICES_DIR = ".devices";
	public static final String INBOX_DIR = ".inbox";

	/**
	 * A sync file found in the folder.
	 */
	public static class Entry {
		public final String type;
		public final String name;
		public final boolean deleted;

		Entry(String type, String name, boolean deleted) {
			this.type = type;
			this.name = name;
			this.deleted = deleted;
		}

		@Override
		public String toString() {
			return (deleted ? DELETED_DIR + "/" : "") + type + "/" + name;
		}
	}

	public static List<String> itemPath(String type, String name) {
		List<String> path = new ArrayList<>();
		path.add(type);
		path.addAll(splitName(name));
		return path;
	}

	public static List<String> deletedMarkerPath(String type, String name) {
		List<String> path = new ArrayList<>();
		path.add(DELETED_DIR);
		path.addAll(itemPath(type, name));
		return path;
	}

	public static List<String> devicePath(String fileName) {
		return Arrays.asList(DEVICES_DIR, fileName);
	}

	public static List<String> inboxPath(String phoneId) {
		return Arrays.asList(INBOX_DIR, phoneId);
	}

	public static List<String> messagePath(String phoneId, String messageId) {
		return Arrays.asList(INBOX_DIR, phoneId, messageId + ".json");
	}

	/**
	 * The sync file at [relativePath] (segments below the sync folder), or null for anything else.
	 */
	public static Entry parse(List<String> relativePath) {
		boolean deleted = !relativePath.isEmpty() && DELETED_DIR.equals(relativePath.get(0));
		List<String> path = deleted ? relativePath.subList(1, relativePath.size()) : relativePath;
		if (path.size() < 2) {
			return null;
		}
		String type = path.get(0);
		if (type.isEmpty() || type.startsWith(".")) {
			return null;
		}
		StringBuilder name = new StringBuilder();
		for (String segment : path.subList(1, path.size())) {
			if (segment.isEmpty()) {
				return null;
			}
			if (name.length() > 0) {
				name.append('/');
			}
			name.append(segment);
		}
		return new Entry(type, name.toString(), deleted);
	}

	/**
	 * The decoded path segments of [href] below [rootSegments], or null if [href] is not inside that folder.
	 * [href] may be an absolute URL or an absolute path, as servers send either.
	 */
	public static List<String> relativize(List<String> rootSegments, String href) {
		List<String> segments = decodedSegments(href);
		if (segments.size() < rootSegments.size()
				|| !segments.subList(0, rootSegments.size()).equals(rootSegments)) {
			return null;
		}
		return new ArrayList<>(segments.subList(rootSegments.size(), segments.size()));
	}

	/**
	 * The non-empty, percent-decoded path segments of a URL or absolute path.
	 */
	public static List<String> decodedSegments(String urlOrPath) {
		String path = urlOrPath;
		int scheme = path.indexOf("://");
		if (scheme >= 0) {
			int slash = path.indexOf('/', scheme + 3);
			path = slash >= 0 ? path.substring(slash) : "/";
		}
		int query = path.indexOf('?');
		if (query >= 0) {
			path = path.substring(0, query);
		}
		List<String> segments = new ArrayList<>();
		for (String segment : path.split("/")) {
			if (!segment.isEmpty()) {
				segments.add(percentDecode(segment));
			}
		}
		return segments;
	}

	static String percentDecode(String s) {
		if (s.indexOf('%') < 0) {
			return s;
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream(s.length());
		int i = 0;
		while (i < s.length()) {
			char c = s.charAt(i);
			if (c == '%' && i + 2 < s.length() && isHex(s.charAt(i + 1)) && isHex(s.charAt(i + 2))) {
				out.write(Integer.parseInt(s.substring(i + 1, i + 3), 16));
				i += 3;
			} else {
				int codePoint = s.codePointAt(i);
				byte[] bytes = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8);
				out.write(bytes, 0, bytes.length);
				i += Character.charCount(codePoint);
			}
		}
		return new String(out.toByteArray(), StandardCharsets.UTF_8);
	}

	private static boolean isHex(char c) {
		return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
	}

	private static List<String> splitName(String name) {
		List<String> segments = new ArrayList<>();
		for (String segment : name.split("/")) {
			if (!segment.isEmpty()) {
				segments.add(segment);
			}
		}
		return segments.isEmpty() ? Collections.singletonList(name) : segments;
	}
}
