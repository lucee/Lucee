/**
 * Copyright (c) 2014, the Railo Company Ltd.
 * Copyright (c) 2015, Lucee Association Switzerland
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either 
 * version 2.1 of the License, or (at your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public 
 * License along with this library.  If not, see <http://www.gnu.org/licenses/>.
 * 
 */
package lucee.runtime.writer;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Collection;
import java.util.zip.GZIPOutputStream;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lucee.commons.lang.StringUtil;
import lucee.runtime.PageContext;
import lucee.runtime.PageContextImpl;
import lucee.runtime.cache.legacy.CacheItem;
import lucee.runtime.net.http.HttpServletResponseWrap;
import lucee.runtime.net.http.ReqRspUtil;
import lucee.runtime.op.Caster;

/**
 * Implementation of a JSpWriter
 */
public class CFMLWriterImpl extends CFMLWriter {

	private static final int BUFFER_SIZE = 10000;
	private OutputStream out;
	private HttpServletResponse response;
	private boolean flushed;
	private StringBuilder htmlHead;
	private StringBuilder htmlBody;
	private StringBuilder buffer;
	private boolean closed = false;
	private boolean closeConn;
	private boolean contentLength;
	private CacheItem cacheItem;
	private HttpServletRequest request;
	private Boolean _allowCompression;
	private PageContext pc;

	/**
	 * constructor of the class
	 * 
	 * @param response Response Object
	 * @param bufferSize buffer Size
	 * @param autoFlush do auto flush Content
	 */
	public CFMLWriterImpl(PageContext pc, HttpServletRequest request, HttpServletResponse response, int bufferSize, boolean autoFlush, boolean closeConn, boolean showVersion,
			boolean contentLength) {
		super(bufferSize, autoFlush);
		this.pc = pc;
		this.request = request;
		this.response = response;
		this.autoFlush = autoFlush;
		this.bufferSize = bufferSize;
		this.closeConn = closeConn;
		this.contentLength = contentLength;
	}

	private void _check() throws IOException {
		if (autoFlush && buffer != null && buffer.length() > bufferSize) {
			_flush(true);
		}
	}

	protected void initOut() throws IOException {
		if (out == null) {
			out = getOutputStream(false);
			// out=response.getWriter();
		}
	}

	@Override
	public void print(char[] arg) throws IOException {
		if (buffer == null) buffer = new StringBuilder(BUFFER_SIZE);
		buffer.append(arg);
		_check();
	}

	@Override
	public void setBufferConfig(int bufferSize, boolean autoFlush) throws IOException {
		this.bufferSize = bufferSize;
		this.autoFlush = autoFlush;
		_check();
	}

	@Override
	public void appendHTMLBody(String text) throws IOException {

		if (htmlBody == null) htmlBody = new StringBuilder(256);

		htmlBody.append(text);
	}

	@Override
	public void writeHTMLBody(String text) throws IOException {

		if (flushed) throw new IOException("Page is already flushed");

		htmlBody = new StringBuilder(text);
	}

	@Override
	public String getHTMLBody() throws IOException {

		if (flushed) throw new IOException("Page is already flushed");

		return htmlBody == null ? "" : htmlBody.toString();
	}

	@Override
	public void flushHTMLBody() throws IOException {
		if (htmlBody != null) {
			if (buffer == null) buffer = new StringBuilder(BUFFER_SIZE);
			buffer.append(htmlBody);
			resetHTMLBody();
		}
	}

	@Override
	public void resetHTMLBody() throws IOException {
		if (flushed) throw new IOException("Page is already flushed");
		htmlBody = null;
	}

	@Override
	public void appendHTMLHead(String text) throws IOException {

		if (flushed) throw new IOException("Page is already flushed");

		if (htmlHead == null) htmlHead = new StringBuilder(256);

		htmlHead.append(text);
	}

	@Override
	public void writeHTMLHead(String text) throws IOException {

		if (flushed) throw new IOException("Page is already flushed");

		htmlHead = new StringBuilder(text);
	}

	@Override
	public String getHTMLHead() throws IOException {

		if (flushed) throw new IOException("Page is already flushed");

		return htmlHead == null ? "" : htmlHead.toString();
	}

	@Override
	public void flushHTMLHead() throws IOException {
		if (htmlHead != null) {
			if (buffer == null) buffer = new StringBuilder(BUFFER_SIZE);
			buffer.append(htmlHead);
			resetHTMLHead();
		}
	}

	@Override
	public void resetHTMLHead() throws IOException {
		if (flushed) throw new IOException("Page is already flushed");
		htmlHead = null;
	}

	/**
	 * just a wrapper function for ACF
	 * 
	 * @throws IOException
	 */
	public void initHeaderBuffer() throws IOException {
		resetHTMLHead();
	}

	@Override
	public void write(char[] cbuf, int off, int len) throws IOException {
		if (buffer == null) buffer = new StringBuilder(BUFFER_SIZE);
		buffer.append(cbuf, off, len);
		_check();
	}

	@Override
	public void clear() throws IOException {
		if (flushed) throw new IOException("Response buffer is already flushed");
		clearBuffer();
	}

	@Override
	public void clearBuffer() {
		buffer = null;
	}

	@Override
	public void flush() throws IOException {
		flushBuffer(this.closeConn);
		out.flush();
		response.flushBuffer();
	}

	private void _flush(boolean closeConn) throws IOException {
		flushBuffer(closeConn);
		out.flush();
		response.flushBuffer();
	}

	/**
	 * Flush the output buffer to the underlying character stream, without flushing the stream itself.
	 * This method is non-private only so that it may be invoked by PrintStream. @throws
	 * IOException @throws
	 */
	protected final void flushBuffer(boolean closeConn) throws IOException {
		if (!flushed && closeConn) {
			response.setHeader("connection", "close");
			// if(showVersion)response.setHeader(Constants.NAME+"-Version", version);

		}
		initOut();
		byte[] barr = _toString(true).getBytes(ReqRspUtil.getCharacterEncoding(null, response));

		if (cacheItem != null && cacheItem.isValid()) {
			cacheItem.store(barr, flushed);
			// writeCache(barr,flushed);
		}
		flushed = true;
		out.write(barr);

		buffer = null; // to not change to clearBuffer, produce problem with CFMLWriterWhiteSpace.clearBuffer
	}

	private String _toString(boolean releaseHeadData) {

		if (htmlBody == null && htmlHead == null) {
			return buffer == null ? "" : buffer.toString();
		}

		String str = buffer == null ? "" : buffer.toString();
		if (htmlHead != null) {

			int index = StringUtil.indexOfIgnoreCase(str, "</head>");
			if (index > -1) {

				str = StringUtil.insertAt(str, htmlHead, index);
			}
			else {

				index = StringUtil.indexOfIgnoreCase(str, "<head>") + 7;
				if (index > 6) {

					str = StringUtil.insertAt(str, htmlHead, index);
				}
				else {

					str = htmlHead.append(str).toString();
				}
			}
		}

		if (htmlBody != null) {

			int index = StringUtil.indexOfIgnoreCase(str, "</body>");
			if (index > -1) {

				str = StringUtil.insertAt(str, htmlBody, index);
			}
			else {

				str += htmlBody.toString();
			}
		}

		if (releaseHeadData) {
			htmlBody = null;
			htmlHead = null;
		}

		return str;
	}

	@Override
	public String toString() {
		return _toString(false);
	}

	@Override
	public void close() throws IOException {
		if (response == null || closed) return;
		// boolean closeConn=true;
		if (out == null) {
			if (response.isCommitted()) {
				closed = true;
				return;
			}
			// print.out(_toString());
			byte[] barr = _toString(true).getBytes(ReqRspUtil.getCharacterEncoding(null, response));

			if (cacheItem != null) {
				cacheItem.store(barr, false);
				// writeCache(barr,false);
			}

			if (closeConn) response.setHeader("connection", "close");
			// if(showVersion)response.setHeader(Constants.NAME+"-Version", version);
			boolean allowCompression;
			if (barr.length <= 512) allowCompression = false;
			else if (_allowCompression != null) allowCompression = _allowCompression.booleanValue();
			else allowCompression = ((PageContextImpl) pc).getAllowCompression();
			out = getOutputStream(allowCompression);

			if (contentLength && !(out instanceof GZIPOutputStream)) ReqRspUtil.setContentLength(response, barr.length);

			out.write(barr);
			out.flush();
			out.close();

			out = null;
		}
		else {
			_flush(closeConn);
			out.close();
			out = null;
		}
		closed = true;
	}

	private OutputStream getOutputStream(boolean allowCompression) throws IOException {

		if (allowCompression && !HttpServletResponseWrap.get()) {
			// the response body depends on the Accept-Encoding request header, so shared caches must know (LDEV-7171)
			addVaryAcceptEncoding(response);

			if (acceptsGzip(ReqRspUtil.getHeader(request, "Accept-Encoding", null))) {
				ServletOutputStream os = response.getOutputStream();
				response.setHeader("Content-Encoding", "gzip");
				// a Content-Length set by the page (cfheader) is the uncompressed size and would not match the gzip body
				response.setContentLength(-1);
				return new GZIPOutputStream(os);
			}
		}
		return response.getOutputStream();
	}

	/**
	 * checks if the given "Accept-Encoding" request header value allows a gzip encoded response. The
	 * coding names are matched case-insensitively, "x-gzip" is treated as "gzip", "*" matches gzip when
	 * gzip is not listed explicitly, and a quality value of 0 (e.g. "gzip;q=0") means not acceptable.
	 * Parsing is done without regex or allocations, as this is called for every compressible response.
	 * 
	 * @param header value of the "Accept-Encoding" header, can be null
	 * @return true if gzip is acceptable
	 */
	public static boolean acceptsGzip(String header) {
		if (header == null) return false;
		final int len = header.length();
		int gzip = -1; // -1: not listed, 0: not acceptable, 1: acceptable
		int star = -1;
		int i = 0, start, end;
		char c;
		while (i < len) {
			// skip separators and whitespace
			c = header.charAt(i);
			if (c == ',' || c == ' ' || c == '\t') {
				i++;
				continue;
			}
			// coding name
			start = i;
			while (i < len && (c = header.charAt(i)) != ',' && c != ';' && c != ' ' && c != '\t')
				i++;
			end = i;

			// parameters, we only care about "q"
			boolean acceptable = true;
			while (i < len && (c = header.charAt(i)) != ',') {
				if (c == ';') {
					i++;
					while (i < len && ((c = header.charAt(i)) == ' ' || c == '\t'))
						i++;
					if (i < len && ((c = header.charAt(i)) == 'q' || c == 'Q')) {
						int j = i + 1;
						while (j < len && ((c = header.charAt(j)) == ' ' || c == '\t'))
							j++;
						if (j < len && header.charAt(j) == '=') {
							j++;
							while (j < len && ((c = header.charAt(j)) == ' ' || c == '\t'))
								j++;
							// qvalue = ( "0" [ "." 0*3DIGIT ] ) / ( "1" [ "." 0*3("0") ] ), zero means "not acceptable"
							boolean zero = true, any = false;
							while (j < len && (((c = header.charAt(j)) >= '0' && c <= '9') || c == '.')) {
								if (c != '0' && c != '.') zero = false;
								if (c != '.') any = true;
								j++;
							}
							if (any && zero) acceptable = false;
							i = j;
						}
						else i++;
					}
				}
				else i++;
			}

			int l = end - start;
			if ((l == 4 && header.regionMatches(true, start, "gzip", 0, 4)) || (l == 6 && header.regionMatches(true, start, "x-gzip", 0, 6))) {
				// if listed more than once, it is acceptable if any entry is acceptable
				if (gzip != 1) gzip = acceptable ? 1 : 0;
			}
			else if (l == 1 && header.charAt(start) == '*') {
				if (star != 1) star = acceptable ? 1 : 0;
			}
		}
		if (gzip != -1) return gzip == 1;
		return star == 1;
	}

	private static void addVaryAcceptEncoding(HttpServletResponse response) {
		// fast path, no Vary header set yet
		if (response.getHeader("Vary") != null) {
			Collection<String> values = response.getHeaders("Vary");
			if (values != null) {
				for (String value: values) {
					if (varyCovers(value)) return;
				}
			}
		}
		response.addHeader("Vary", "Accept-Encoding");
	}

	/**
	 * checks if a "Vary" header value already covers "Accept-Encoding" (contains it or is "*")
	 * 
	 * @param value value of a "Vary" header, can be null
	 * @return true if "Accept-Encoding" does not need to be added
	 */
	public static boolean varyCovers(String value) {
		if (value == null) return false;
		final int len = value.length();
		int i = 0, start, l;
		char c;
		while (i < len) {
			c = value.charAt(i);
			if (c == ',' || c == ' ' || c == '\t') {
				i++;
				continue;
			}
			start = i;
			while (i < len && (c = value.charAt(i)) != ',' && c != ' ' && c != '\t')
				i++;
			l = i - start;
			if (l == 1 && value.charAt(start) == '*') return true;
			if (l == 15 && value.regionMatches(true, start, "Accept-Encoding", 0, 15)) return true;
		}
		return false;
	}

	@Override
	public int getRemaining() {
		return bufferSize - (buffer == null ? 0 : buffer.length());
	}

	@Override
	public void newLine() throws IOException {
		println();
	}

	@Override
	public void print(boolean arg) throws IOException {
		print(arg ? new char[] { 't', 'r', 'u', 'e' } : new char[] { 'f', 'a', 'l', 's', 'e' });
	}

	@Override
	public void print(char arg) throws IOException {
		if (buffer == null) buffer = new StringBuilder(BUFFER_SIZE);
		buffer.append(arg);
		_check();
	}

	@Override
	public void print(int arg) throws IOException {
		_print(String.valueOf(arg));
	}

	@Override
	public void print(long arg) throws IOException {
		_print(String.valueOf(arg));

	}

	@Override
	public void print(float arg) throws IOException {
		_print(String.valueOf(arg));
	}

	@Override
	public void print(double arg) throws IOException {
		_print(String.valueOf(arg));
	}

	@Override
	public void print(String arg) throws IOException {
		if (buffer == null) buffer = new StringBuilder(BUFFER_SIZE);
		buffer.append(arg);
		_check();
	}

	@Override
	public void print(Object arg) throws IOException {
		_print(String.valueOf(arg));
	}

	@Override
	public void println() throws IOException {
		_print("\n");

	}

	@Override
	public void println(boolean arg) throws IOException {
		print(arg ? new char[] { 't', 'r', 'u', 'e', '\n' } : new char[] { 'f', 'a', 'l', 's', 'e', '\n' });
	}

	@Override
	public void println(char arg) throws IOException {
		print(new char[] { arg, '\n' });
	}

	@Override
	public void println(int arg) throws IOException {
		print(arg);
		println();
	}

	@Override
	public void println(long arg) throws IOException {
		print(arg);
		println();
	}

	@Override
	public void println(float arg) throws IOException {
		print(arg);
		println();
	}

	@Override
	public void println(double arg) throws IOException {
		print(arg);
		println();
	}

	@Override
	public void println(char[] arg) throws IOException {
		print(arg);
		println();
	}

	@Override
	public void println(String arg) throws IOException {
		_print(arg);
		println();
	}

	@Override
	public void println(Object arg) throws IOException {
		print(arg);
		println();
	}

	@Override
	public void write(char[] cbuf) throws IOException {
		print(cbuf);
	}

	@Override
	public void write(int c) throws IOException {
		print((char) c);
	}

	@Override
	public void write(String str, int off, int len) throws IOException {
		write(str.toCharArray(), off, len);
	}

	@Override
	public void write(String str) throws IOException {
		if (buffer == null) buffer = new StringBuilder(BUFFER_SIZE);
		buffer.append(str);
		_check();
	}

	@Override
	public void writeRaw(String str) throws IOException {
		_print(str);
	}

	/**
	 * @return Returns the flushed.
	 */
	public boolean isFlushed() {
		return flushed;
	}

	@Override
	public void setClosed(boolean closed) {
		this.closed = closed;
	}

	private void _print(String arg) throws IOException {
		if (buffer == null) buffer = new StringBuilder(BUFFER_SIZE);
		buffer.append(arg);
		_check();
	}

	@Override
	public OutputStream getResponseStream() throws IOException {
		initOut();
		return out;
	}

	@Override
	public void doCache(lucee.runtime.cache.legacy.CacheItem ci) {
		this.cacheItem = ci;
	}

	/**
	 * @return the cacheResource
	 */
	@Override
	public CacheItem getCacheItem() {
		return cacheItem;
	}

	// only for compatibility to other vendors
	public String getString() {
		return toString();
	}

	@Override
	public void setAllowCompression(boolean allowCompression) {
		this._allowCompression = Caster.toBoolean(allowCompression);
	}

}