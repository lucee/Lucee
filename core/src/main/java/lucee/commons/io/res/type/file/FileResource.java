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
package lucee.commons.io.res.type.file;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.CopyOption;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributes;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserDefinedFileAttributeView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import lucee.commons.io.IOUtil;
import lucee.commons.io.ModeUtil;
import lucee.commons.io.SystemUtil;
import lucee.commons.io.log.LogUtil;
import lucee.commons.io.res.ContentType;
import lucee.commons.io.res.Resource;
import lucee.commons.io.res.ResourceProvider;
import lucee.commons.io.res.filter.ResourceFilter;
import lucee.commons.io.res.filter.ResourceNameFilter;
import lucee.commons.io.res.util.ResourceOutputStream;
import lucee.commons.io.res.util.ResourceUtil;
import lucee.commons.lang.ExceptionUtil;

/**
 * Implementation og Resource for the local filesystem (java.io.File)
 */
public final class FileResource extends File implements Resource {

	private static final long serialVersionUID = -6856656594615376447L;
	private static final CopyOption[] COPY_OPTIONS = new CopyOption[] { StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES };
	private static final boolean IS_WINDOWS = SystemUtil.isWindows();
	private static final boolean IS_UNIX = SystemUtil.isUnix();
	private static final String READONLY_ATTRIBUTE = "lucee.readonly";

	private final FileResourceProvider provider;

	/**
	 * Constructor for the factory
	 * 
	 * @param pathname
	 */
	FileResource(FileResourceProvider provider, String pathname) {
		super(pathname);
		this.provider = provider;
	}

	/**
	 * Inner Constr constructor to create parent/child
	 * 
	 * @param parent
	 * @param child
	 */
	private FileResource(FileResourceProvider provider, File parent, String child) {
		super(parent, child);
		this.provider = provider;
	}

	@Override
	public void copyFrom(Resource res, boolean append) throws IOException {

		if (res instanceof File && (!append || !this.isFile())) {
			try {
				Files.copy(((File) res).toPath(), this.toPath(), COPY_OPTIONS);
				applyPermissionsAfterCopy(this, res, true);
				return;
			}
			catch (Exception e) {
				LogUtil.warn("file-resource-provider", e);
			}
		}

		IOUtil.copy(res, this.getOutputStream(append), true);
		applyPermissionsAfterCopy(this, res, false);
	}

	@Override
	public void copyTo(Resource res, boolean append) throws IOException {

		if (res instanceof File && (!append || !res.isFile())) {
			try {
				Files.copy(this.toPath(), ((File) res).toPath(), COPY_OPTIONS);
				applyPermissionsAfterCopy(res, this, true);
				return;
			}
			catch (Exception e) {
				LogUtil.warn("file-resource-provider", e);
			}
		}

		IOUtil.copy(this, res.getOutputStream(append), true);
		applyPermissionsAfterCopy(res, this, false);
	}

	/**
	 * LDEV-6095: after copy, ensure the owner can read/write the new file without altering group/other
	 * bits (ModeUtil-based setReadable/setWritable would set all roles and break mode preservation).
	 * When {@code attributeCopyUsed} is true, {@link StandardCopyOption#COPY_ATTRIBUTES} already copied
	 * readonly/hidden/etc.; only add missing owner write when the POSIX mode lacks it (e.g. chmod 444).
	 * Readonly set via {@link #setWritable(boolean)} is tracked with a user xattr so it can be
	 * distinguished from a plain {@code fileSetAccessMode} change during copy.
	 */
	private static void applyPermissionsAfterCopy(Resource dest, Resource source, boolean attributeCopyUsed) {
		if (dest instanceof FileResource) {
			((FileResource) dest).applyPermissionsAfterCopy(source, attributeCopyUsed);
			return;
		}
		if (dest instanceof File) {
			applyPermissionsAfterCopy(((File) dest).toPath(), source, attributeCopyUsed);
		}
	}

	private void applyPermissionsAfterCopy(Resource source, boolean attributeCopyUsed) {
		if (IS_UNIX) {
			applyPermissionsAfterCopyUnix(this, source, attributeCopyUsed);
			return;
		}

		if (attributeCopyUsed && !source.isWriteable()) return;
		ensureOwnerReadWriteJava();
	}

	private static void applyPermissionsAfterCopy(Path dest, Resource source, boolean attributeCopyUsed) {
		if (IS_UNIX) {
			applyPermissionsAfterCopyUnix(dest, source, attributeCopyUsed);
			return;
		}

		if (attributeCopyUsed && !source.isWriteable()) return;
		File f = dest.toFile();
		f.setReadable(true);
		f.setWritable(true);
	}

	private static void applyPermissionsAfterCopyUnix(Resource dest, Resource source, boolean attributeCopyUsed) {
		try {
			if (hasReadonlyAttribute(source)) {
				copyReadonlyAttribute(source, dest);
				if (!attributeCopyUsed) setReadonlyOnDest(dest);
				return;
			}

			if (attributeCopyUsed) {
				int destMode = getDestMode(dest);
				if (!ModeUtil.isWritable(destMode)) {
					ensureOwnerReadWrite(dest);
				}
				return;
			}

			if (sourceCanExecute(source) && !destCanExecute(dest)) {
				ensureOwnerExecutable(dest);
			}
			if (!ModeUtil.isWritable(getSourceMode(source)) || (source.isWriteable() && !dest.isWriteable())) {
				ensureOwnerReadWrite(dest);
			}
		}
		catch (IOException e) {
			LogUtil.warn("file-resource-provider", e);
		}
	}

	private static void applyPermissionsAfterCopyUnix(Path dest, Resource source, boolean attributeCopyUsed) {
		try {
			if (hasReadonlyAttribute(source)) {
				copyReadonlyAttribute(source, dest);
				if (!attributeCopyUsed) dest.toFile().setReadOnly();
				return;
			}

			if (attributeCopyUsed) {
				int destMode = getMode(dest);
				if (!ModeUtil.isWritable(destMode)) {
					ensureOwnerReadWrite(dest);
				}
				return;
			}

			File destFile = dest.toFile();
			if (sourceCanExecute(source) && !destFile.canExecute()) {
				ensureOwnerExecutable(dest);
			}
			if (!ModeUtil.isWritable(getSourceMode(source)) || (source.isWriteable() && !destFile.canWrite())) {
				ensureOwnerReadWrite(dest);
			}
		}
		catch (IOException e) {
			LogUtil.warn("file-resource-provider", e);
		}
	}

	private static void setReadonlyOnDest(Resource dest) {
		if (dest instanceof FileResource) {
			((FileResource) dest).setWritable(false);
		}
		else if (dest instanceof File) {
			((File) dest).setReadOnly();
		}
	}

	private static void copyReadonlyAttribute(Resource source, Resource dest) throws IOException {
		if (dest instanceof FileResource) {
			copyReadonlyAttribute(source, ((FileResource) dest).toPath());
		}
		else if (dest instanceof File) {
			copyReadonlyAttribute(source, ((File) dest).toPath());
		}
	}

	private static void copyReadonlyAttribute(Resource source, Path dest) throws IOException {
		setReadonlyAttribute(dest, true);
	}

	private static int getSourceMode(Resource source) {
		if (source instanceof FileResource) return ((FileResource) source).getMode();
		if (source instanceof File) return getMode(((File) source).toPath());
		return 0;
	}

	private static boolean sourceCanExecute(Resource source) {
		return source instanceof File && ((File) source).canExecute();
	}

	private static boolean destCanExecute(Resource dest) {
		return dest instanceof File && ((File) dest).canExecute();
	}

	private static int getDestMode(Resource dest) {
		if (dest instanceof FileResource) return ((FileResource) dest).getMode();
		if (dest instanceof File) return getMode(((File) dest).toPath());
		return 0;
	}

	private static boolean hasReadonlyAttribute(Resource res) {
		if (!(res instanceof File)) return false;
		return hasReadonlyAttribute(((File) res).toPath());
	}

	private static boolean hasReadonlyAttribute(Path path) {
		try {
			UserDefinedFileAttributeView view = Files.getFileAttributeView(path, UserDefinedFileAttributeView.class);
			if (view == null || !view.list().contains(READONLY_ATTRIBUTE)) return false;
			int size = view.size(READONLY_ATTRIBUTE);
			ByteBuffer buf = ByteBuffer.allocate(size);
			view.read(READONLY_ATTRIBUTE, buf);
			buf.flip();
			return buf.get() != 0;
		}
		catch (Exception e) {
			return false;
		}
	}

	private static void setReadonlyAttribute(Path path, boolean readonly) throws IOException {
		UserDefinedFileAttributeView view = Files.getFileAttributeView(path, UserDefinedFileAttributeView.class);
		if (view == null) return;
		if (readonly) view.write(READONLY_ATTRIBUTE, ByteBuffer.wrap(new byte[] { 1 }));
		else {
			try {
				view.delete(READONLY_ATTRIBUTE);
			}
			catch (IOException e) {
				// attribute was not set
			}
		}
	}

	private static void ensureOwnerReadWrite(Resource dest) throws IOException {
		if (dest instanceof FileResource) {
			((FileResource) dest).ensureOwnerReadWrite();
		}
		else if (dest instanceof File) {
			ensureOwnerReadWrite(((File) dest).toPath());
		}
	}

	private static void ensureOwnerExecutable(Resource dest) throws IOException {
		if (dest instanceof FileResource) {
			((FileResource) dest).ensureOwnerExecutable();
		}
		else if (dest instanceof File) {
			ensureOwnerExecutable(((File) dest).toPath());
		}
	}

	private void ensureOwnerReadWrite() {
		try {
			provider.lock(this);
			ensureOwnerReadWrite(toPath());
		}
		catch (IOException e) {
			LogUtil.warn("file-resource-provider", e);
		}
		finally {
			provider.unlock(this);
		}
	}

	private static void ensureOwnerReadWrite(Path path) throws IOException {
		Set<PosixFilePermission> perms = new HashSet<>(Files.getPosixFilePermissions(path));
		perms.add(PosixFilePermission.OWNER_READ);
		perms.add(PosixFilePermission.OWNER_WRITE);
		Files.setPosixFilePermissions(path, perms);
	}

	private void ensureOwnerExecutable() {
		try {
			provider.lock(this);
			ensureOwnerExecutable(toPath());
		}
		catch (IOException e) {
			LogUtil.warn("file-resource-provider", e);
		}
		finally {
			provider.unlock(this);
		}
	}

	private static void ensureOwnerExecutable(Path path) throws IOException {
		Set<PosixFilePermission> perms = new HashSet<>(Files.getPosixFilePermissions(path));
		perms.add(PosixFilePermission.OWNER_EXECUTE);
		Files.setPosixFilePermissions(path, perms);
	}

	private void ensureOwnerReadWriteJava() {
		super.setReadable(true);
		super.setWritable(true);
	}

	public Resource getNormalizedResource() {
		return new FileResource(provider, getNormalizedPath());
	}

	public String getNormalizedPath() {
		return toPath().normalize().toString();
	}

	@Override
	public Resource getAbsoluteResource() {
		return new FileResource(provider, getAbsolutePath());
	}

	@Deprecated // use getNormalizedResource instead
	@Override
	public Resource getCanonicalResource() throws IOException {
		return new FileResource(provider, getNormalizedPath());
	}

	@Deprecated // use getNormalizedPath instead
	@Override
	public String getCanonicalPath() {
		return toPath().normalize().toString();
	}

	@Override
	public Resource getParentResource() {
		String p = getParent();
		if (p == null) return null;
		return new FileResource(provider, p);
	}

	@Override
	public Resource[] listResources() {
		String[] files = list();
		if (files == null) return null;

		Resource[] resources = new Resource[files.length];
		for (int i = 0; i < files.length; i++) {
			resources[i] = getRealResource(files[i]);
		}
		return resources;
	}

	@Override
	public String[] list(ResourceFilter filter) {
		String[] files = list();
		if (files == null) return null;

		List<String> list = new ArrayList<String>();
		FileResource res;
		for (int i = 0; i < files.length; i++) {
			res = new FileResource(provider, this, files[i]);
			if (filter.accept(res)) list.add(files[i]);
		}
		return list.toArray(new String[list.size()]);
	}

	@Override
	public Resource[] listResources(ResourceFilter filter) {
		String[] files = list();
		if (files == null) return null;

		List<Resource> list = new ArrayList<Resource>();
		Resource res;
		for (int i = 0; i < files.length; i++) {
			res = getRealResource(files[i]);
			if (filter.accept(res)) list.add(res);
		}
		return list.toArray(new FileResource[list.size()]);
	}

	@Override
	public String[] list(ResourceNameFilter filter) {
		String[] files = list();
		if (files == null) return null;
		List<String> list = new ArrayList<String>();
		for (int i = 0; i < files.length; i++) {
			if (filter.accept(this, files[i])) list.add(files[i]);
		}
		return list.toArray(new String[list.size()]);
	}

	@Override
	public Resource[] listResources(ResourceNameFilter filter) {
		String[] files = list();
		if (files == null) return null;

		List<Resource> list = new ArrayList<Resource>();
		for (int i = 0; i < files.length; i++) {
			if (filter.accept(this, files[i])) list.add(getRealResource(files[i]));
		}
		return list.toArray(new Resource[list.size()]);
	}

	@Override
	public void moveTo(Resource dest) throws IOException {
		if (this.equals(dest)) return;
		boolean done = false;
		if (dest instanceof File) {
			provider.lock(this);
			try {
				if (dest.exists() && !dest.delete())
					throw new IOException("Can't move file [" + this.getAbsolutePath() + "] cannot remove existing file [" + dest.getAbsolutePath() + "]");

				done = super.renameTo((File) dest);
				/*
				 * if(!super.renameTo((File)dest)) { throw new
				 * IOException("can't move file "+this.getAbsolutePath()+" to destination resource "+dest.
				 * getAbsolutePath()); }
				 */
			}
			finally {
				provider.unlock(this);
			}
		}
		if (!done) {
			// a directory cannot be streamed, move it child by child (e.g. to another resource provider)
			if (isDirectory()) {
				ResourceUtil.moveTo(this, dest, false);
				return;
			}
			ResourceUtil.checkMoveToOK(this, dest);
			IOUtil.copy(getInputStream(), dest, true);
			if (!this.delete()) {
				throw new IOException("Can't delete resource [" + this.getAbsolutePath() + "]");
			}
		}
	}

	@Override
	public InputStream getInputStream() throws IOException {
		// provider.lock(this);
		provider.read(this);
		try {
			return new BufferedInputStream(Files.newInputStream(toPath(), StandardOpenOption.READ));
			// return new BufferedInputStream(new FileInputStream(this));
		}
		catch (NoSuchFileException nsfe) {
			throw ExceptionUtil.toFileNotFoundException(nsfe);
		}
		catch (IOException ioe) {
			// provider.unlock(this);
			throw ioe;
		}
	}

	@Override
	public OutputStream getOutputStream() throws IOException {
		return getOutputStream(false);
	}

	@Override
	public OutputStream getOutputStream(boolean append) throws IOException {
		provider.lock(this);
		try {
			if (!super.exists() && !super.createNewFile()) {
				// maybe createNewFile failed, because it got generated by another process
				try {
					Files.createFile(toPath());
				}
				// ignore this
				catch (FileAlreadyExistsException faee) {
					LogUtil.warn("file-resource-provider", faee);
				}
				catch (IOException ioe) {
					Resource p = getParentResource();
					if (p != null && !p.isDirectory()) {
						IOException e = new IOException("parent directory [" + p + "] does not exist");
						ExceptionUtil.initCauseEL(e, ioe);
						throw e;
					}
					throw ioe;
				}
			}
			return new BufferedOutputStream(new ResourceOutputStream(this, new FileOutputStream(this, append)));
		}
		catch (IOException ioe) {
			Resource p = getParentResource();
			if (p != null && !p.isDirectory()) {
				IOException e = new IOException("parent directory [" + p + "] does not exist");
				ExceptionUtil.initCauseEL(e, ioe);
				ioe = e;
			}
			provider.unlock(this);
			throw ioe;
		}
	}

	@Override
	public void createFile(boolean createParentWhenNotExists) throws IOException {
		provider.lock(this);
		try {
			if (createParentWhenNotExists) {
				File p = super.getParentFile();
				if (!p.exists()) Files.createDirectories(p.toPath());
			}
			Files.createFile(toPath());
		}
		finally {
			provider.unlock(this);
		}
	}

	@Override
	public void remove(boolean alsoRemoveChildren) throws IOException {
		Path p = toPath();
		provider.lock(this);
		try {
			if (alsoRemoveChildren && isDirectory()) {
				// LDEV-4014 other threads may remove the same entries at the same time, an entry that is already gone is fine
				Files.walkFileTree(p, new SimpleFileVisitor<Path>() {
					@Override
					public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
						deleteIfExists(file);
						return FileVisitResult.CONTINUE;
					}

					@Override
					public FileVisitResult visitFileFailed(Path file, IOException exc) throws IOException {
						if (isGone(file, exc)) return FileVisitResult.CONTINUE;
						throw exc;
					}

					@Override
					public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
						if (exc != null && !isGone(dir, exc)) {
							throw exc;
						}
						// Skip deleting the root directory itself, we'll do that outside the walkFileTree
						if (!dir.equals(p)) {
							deleteIfExists(dir);
						}
						return FileVisitResult.CONTINUE;
					}
				});
			}
			try {
				Files.delete(p);
			}
			catch (NoSuchFileException nfse) {
				throw new IOException("Can't delete [" + this + "], as it doesn't exist", nfse);
			}
			catch (DirectoryNotEmptyException dne) {
				throw new IOException("Can't delete directory as it's not empty [" + this + "]", dne);
			}
			catch (IOException e) {
				// removed by another thread at the same time (e.g. on Windows without NoSuchFileException), same as NoSuchFileException
				if (isGone(p, e)) throw new IOException("Can't delete [" + this + "], as it doesn't exist", e);
				throw new IOException("Can't delete [" + this + "], " + e.getMessage(), e);
			}
		}
		finally {
			provider.unlock(this);
		}
	}

	private static void deleteIfExists(Path path) throws IOException {
		try {
			Files.delete(path);
		}
		catch (IOException e) {
			// removed by somebody else in the meantime
			if (!isGone(path, e)) throw e;
		}
	}

	/**
	 * true if the entry was removed by somebody else in the meantime. On Windows the losing thread
	 * may not get a NoSuchFileException but an AccessDeniedException / FileSystemException, so for any
	 * other IOException we check again if the entry is known to be gone. If its existence cannot be
	 * determined, or it is still there (e.g. a real lock by another process), the exception is thrown.
	 * Only called on the exception path.
	 */
	private static boolean isGone(Path path, IOException e) {
		if (e instanceof NoSuchFileException) return true;
		return Files.notExists(path, LinkOption.NOFOLLOW_LINKS);
	}

	@Override
	public String getReal(String realpath) {
		if (realpath.length() <= 2) {
			if (realpath.length() == 0) return getPath();
			if (realpath.equals(".")) return getPath();
			if (realpath.equals("..")) return getParent();
		}
		return new FileResource(provider, this, realpath).getPath();
	}

	@Override
	public Resource getRealResource(String realpath) {
		if (realpath.length() <= 2) {
			if (realpath.length() == 0) return this;
			if (realpath.equals(".")) return this;
			if (realpath.equals("..")) return getParentResource();
		}
		return new FileResource(provider, this, realpath);
	}

	public ContentType getContentType() {
		return ResourceUtil.getContentType(this);
	}

	@Override
	public void createDirectory(boolean createParentWhenNotExists) throws IOException {
		provider.lock(this);
		try {
			if (createParentWhenNotExists) Files.createDirectories(toPath());
			else Files.createDirectory(toPath());
		}
		finally {
			provider.unlock(this);
		}
	}

	@Override
	public ResourceProvider getResourceProvider() {
		return provider;
	}

	@Override
	public boolean isReadable() {
		return canRead();
	}

	@Override
	public boolean isWriteable() {
		return canWrite();
	}

	@Override
	public boolean renameTo(Resource dest) {
		try {
			moveTo(dest);
			return true;
		}
		catch (IOException e) {}
		return false;
	}

	@Override
	public boolean isArchive() {
		return getAttribute(ATTRIBUTE_ARCHIVE);
	}

	@Override
	public boolean isSystem() {
		return getAttribute(ATTRIBUTE_SYSTEM);
	}

	@Override
	public int getMode() {
		if (!exists()) return 0;
		if (IS_UNIX) {
			try {
				PosixFileAttributes attrs = Files.readAttributes(toPath(), PosixFileAttributes.class);
				Set<PosixFilePermission> permissions = attrs.permissions();
				return ModeUtil.toOctalMode(PosixFilePermissions.toString(permissions));
			}
			catch (Exception e) {
				LogUtil.warn("file-resource-provider", e);
			}

		}
		int mode = IS_WINDOWS && exists() ? 0111 : 0;
		if (super.canRead()) mode += 0444;
		if (super.canWrite()) mode += 0222;
		return mode;
	}

	public static int getMode(Path path) {
		if (!Files.exists(path)) return 0;
		if (IS_UNIX) {
			try {
				PosixFileAttributes attrs = Files.readAttributes(path, PosixFileAttributes.class);
				Set<PosixFilePermission> permissions = attrs.permissions();
				return ModeUtil.toOctalMode(PosixFilePermissions.toString(permissions));
			}
			catch (Exception e) {
				LogUtil.warn("file-resource-provider", e);
			}

		}
		int mode = IS_WINDOWS ? 0111 : 0;
		if (Files.isReadable(path)) mode += 0444;
		if (Files.isWritable(path)) mode += 0222;
		return mode;
	}

	@Override
	public void setMode(int mode) throws IOException {
		// TODO for windows do it with help of NIO functions
		if (!IS_UNIX) return;
		mode = ModeUtil.extractPermissions(mode, true); // we only need the permission part
		try {
			provider.lock(this);
			// print.ln(ModeUtil.toStringMode(mode));
			String permissions = ModeUtil.fromOctalMode(mode);
			Files.setPosixFilePermissions(toPath(), PosixFilePermissions.fromString(permissions));
		}
		catch (IOException ioe) {
			IOException e = new IOException("Error setting mode: [" + toString() + "]");
			ExceptionUtil.initCauseEL(e, ioe);
			throw e;
		}
		finally {
			provider.unlock(this);
		}
	}

	@Override
	public void setArchive(boolean value) throws IOException {
		setAttribute(ATTRIBUTE_ARCHIVE, value);
	}

	@Override
	public void setHidden(boolean value) throws IOException {
		setAttribute(ATTRIBUTE_HIDDEN, value);
	}

	@Override
	public void setSystem(boolean value) throws IOException {
		setAttribute(ATTRIBUTE_SYSTEM, value);
	}

	@Override

	public boolean setReadable(boolean value) {
		if (!IS_UNIX) return false;
		try {
			setMode(ModeUtil.setReadable(getMode(), value));
			return true;
		}
		catch (IOException e) {
			return false;
		}
	}

	@Override
	public boolean setWritable(boolean value) {
		// setReadonly
		if (!value) {
			if (IS_UNIX) {
				try {
					setReadonlyAttribute(toPath(), true);
				}
				catch (IOException e) {
					return false;
				}
			}
			try {
				provider.lock(this);
				if (!super.setReadOnly()) throw new IOException("Can't set resource read-only");
			}
			catch (IOException ioe) {
				if (IS_UNIX) {
					try {
						setReadonlyAttribute(toPath(), false);
					}
					catch (IOException e) {
						// ignore cleanup failure
					}
				}
				return false;
			}
			finally {
				provider.unlock(this);
			}
			return true;
		}

		if (IS_UNIX) {
			try {
				if (!super.setWritable(true)) {
					setMode(ModeUtil.setWritable(getMode(), value));
				}
				setReadonlyAttribute(toPath(), false);
			}
			catch (IOException e) {
				return false;
			}
			return true;
		}

		try {
			provider.lock(this);
			Files.setAttribute(toPath(), "dos:readonly", !value);
		}
		catch (IOException ioe) {
			return false;
		}
		finally {
			provider.unlock(this);
		}
		return true;
	}

	@Override
	public boolean createNewFile() {
		try {
			provider.lock(this);
			return super.createNewFile();
		}
		catch (IOException e) {
			return false;
		}
		finally {
			provider.unlock(this);
		}
	}

	@Override
	public boolean canRead() {
		try {
			provider.read(this);
		}
		catch (IOException e) {
			return false;
		}
		return super.canRead();
	}

	@Override
	public boolean canWrite() {
		try {
			provider.read(this);
		}
		catch (IOException e) {
			return false;
		}
		return super.canWrite();
	}

	@Override
	public boolean delete() {
		try {
			provider.lock(this);
			return super.delete();
		}
		catch (IOException e) {
			return false;
		}
		finally {
			provider.unlock(this);
		}
	}

	@Override
	public boolean exists() {
		try {
			provider.read(this);
		}
		catch (IOException e) {}

		return super.exists();
	}

	@Override
	public boolean isAbsolute() {
		try {
			provider.read(this);
		}
		catch (IOException e) {
			return false;
		}
		return super.isAbsolute();
	}

	@Override
	public boolean isDirectory() {
		try {
			provider.read(this);
		}
		catch (IOException e) {
			return false;
		}
		return super.isDirectory();
	}

	@Override
	public boolean isFile() {
		try {
			provider.read(this);
		}
		catch (IOException e) {
			return false;
		}
		return super.isFile();
	}

	@Override
	public boolean isHidden() {
		try {
			provider.read(this);
		}
		catch (IOException e) {
			return false;
		}
		return super.isHidden();
	}

	@Override
	public long lastModified() {
		try {
			provider.read(this);
		}
		catch (IOException e) {
			return 0;
		}
		return super.lastModified();
	}

	/**
	 * LDEV-3699: reads what is needed to list this resource (type, size, last modified and on Windows
	 * the read only and hidden attributes) with a single file system call. Returns null if the
	 * attributes can't be read, in that case isDirectory(), length(), lastModified() etc. have to be
	 * used.
	 */
	public BasicFileAttributes readListAttributes() {
		try {
			provider.read(this);
			return IS_WINDOWS ? Files.readAttributes(toPath(), DosFileAttributes.class) : Files.readAttributes(toPath(), BasicFileAttributes.class);
		}
		catch (IOException e) {
			return null;
		}
	}

	@Override
	public long length() {
		try {
			provider.read(this);
		}
		catch (IOException e) {
			return 0;
		}
		return super.length();
	}

	@Override
	public String[] list() {
		try {
			provider.read(this);
		}
		catch (IOException e) {
			return null;
		}
		return super.list();
	}

	@Override
	public boolean mkdir() {
		try {
			provider.lock(this);
			return super.mkdir();
		}
		catch (IOException e) {
			return false;
		}
		finally {
			provider.unlock(this);
		}
	}

	@Override
	public boolean mkdirs() {
		try {
			provider.lock(this);
			return _mkdirs();

		}
		catch (IOException e) {
			return false;
		}
		finally {
			provider.unlock(this);
		}
	}

	private boolean _mkdirs() {
		if (super.exists()) return false;
		if (super.mkdir()) return true;

		File parent = super.getParentFile();
		return (parent != null) && (parent.mkdirs() && super.mkdir());
	}

	@Override
	public boolean setLastModified(long time) {
		try {
			provider.lock(this);
			return super.setLastModified(time);
		}
		catch (Throwable t) {// IllegalArgumentException or IOException
			ExceptionUtil.rethrowIfNecessary(t);
			return false;
		}
		finally {
			provider.unlock(this);
		}

	}

	@Override
	public boolean setReadOnly() {
		try {
			provider.lock(this);
			return super.setReadOnly();
		}
		catch (IOException e) {
			return false;
		}
		finally {
			provider.unlock(this);
		}
	}

	@Override
	public boolean getAttribute(short attribute) {
		if (!IS_WINDOWS) return false;

		try {
			provider.lock(this);
			DosFileAttributes attr = Files.readAttributes(this.toPath(), DosFileAttributes.class);
			if (attribute == ATTRIBUTE_ARCHIVE) {
				return attr.isArchive();
			}
			else if (attribute == ATTRIBUTE_HIDDEN) {
				return attr.isHidden();
			}
			else if (attribute == ATTRIBUTE_SYSTEM) {
				return attr.isSystem();
			}
			else {
				return false;
			}
		}
		catch (Exception e) {
			return false;
		}
		finally {
			provider.unlock(this);
		}
	}

	@Override
	public void setAttribute(short attribute, boolean value) throws IOException {
		if (!IS_WINDOWS) return;

		provider.lock(this);
		try {
			if (attribute == ATTRIBUTE_ARCHIVE) {
				Files.setAttribute(this.toPath(), "dos:archive", value);
			}
			else if (attribute == ATTRIBUTE_HIDDEN) {
				Files.setAttribute(this.toPath(), "dos:hidden", value);
			}
			else if (attribute == ATTRIBUTE_SYSTEM) {
				Files.setAttribute(this.toPath(), "dos:system", value);
			}
		}
		catch (IOException e) {
			return;
		}
		finally {
			provider.unlock(this);
		}
	}

	@Override
	public boolean equals(Object other) {
		if (provider.isCaseSensitive()) return super.equals(other);
		if (!(other instanceof File)) return false;
		return getAbsolutePath().equalsIgnoreCase(((File) other).getAbsolutePath());
	}
}
