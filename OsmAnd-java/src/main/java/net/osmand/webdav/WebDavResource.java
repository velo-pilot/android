package net.osmand.webdav;

/**
 * One entry of a WebDAV PROPFIND answer.
 */
public class WebDavResource {

	private final String href;
	private final boolean collection;
	private final long size;
	private final long lastModified;
	private final String etag;

	public WebDavResource(String href, boolean collection, long size, long lastModified, String etag) {
		this.href = href;
		this.collection = collection;
		this.size = size;
		this.lastModified = lastModified;
		this.etag = etag;
	}

	/**
	 * The href exactly as the server sent it: percent-encoded, usually an absolute path.
	 */
	public String getHref() {
		return href;
	}

	public boolean isCollection() {
		return collection;
	}

	public long getSize() {
		return size;
	}

	/**
	 * Server time of the last change in milliseconds (WebDAV only has whole seconds), 0 if unknown.
	 */
	public long getLastModified() {
		return lastModified;
	}

	public String getEtag() {
		return etag;
	}

	@Override
	public String toString() {
		return href + (collection ? " (dir)" : " (" + size + ")") + " lastModified=" + lastModified;
	}
}
