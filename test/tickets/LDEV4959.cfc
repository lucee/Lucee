component extends="org.lucee.cfml.test.LuceeTestCase" labels="zip" {

	function beforeAll() {
		variables.dir = server._getTempDir("LDEV4959");
		if (!directoryExists(variables.dir)) directoryCreate(variables.dir);
	}

	function afterAll() {
		if (structKeyExists(variables, "dir") && directoryExists(variables.dir)) {
			directoryDelete(variables.dir, true);
		}
	}

	function run(testResults, testBox) {
		describe("LDEV-4959: zip:// entry index and per-entry extract", function() {

			it(title="fileExists and directoryList do not unpack every entry to the temp directory", body=function() {
				var unused = uniqueName() & "-big.bin";
				var small = uniqueName() & "-small.txt";
				var zip = createArchive("lookup", { "#small#": "hello", "#unused#": repeatString("x", 1024 * 64) });
				expect(fileExists("zip://" & zip & "!/" & small)).toBeTrue();
				expect(directoryExists("zip://" & zip & "!/")).toBeTrue();
				var names = directoryList("zip://" & zip & "!", false, "name");
				expect(arrayLen(names) >= 2).toBeTrue();
				expect(tempHasFile(unused)).toBeFalse("listing a zip should not copy unread entries into the temp directory");
				expect(tempHasFile(small)).toBeFalse("listing a zip should not extract an entry that was not read");
			});

			it(title="reading one entry returns its content and does not unpack unread entries", body=function() {
				var unused = uniqueName() & "-big.bin";
				var zip = createArchive("readone", { "small.txt": "payload-4959", "#unused#": repeatString("y", 1024 * 64) });
				expect(fileRead("zip://" & zip & "!/small.txt")).toBe("payload-4959");
				expect(fileExists("zip://" & zip & "!/" & unused)).toBeTrue();
				expect(tempHasFile(unused)).toBeFalse("an entry that was not read should not be copied to the temp directory");
			});

			it(title="a missing archive is not created when it is only looked up", body=function() {
				var missing = variables.dir & "/missing-#uniqueName()#.zip";
				expect(fileExists(missing)).toBeFalse();
				expect(fileExists("zip://" & missing & "!/no-such.txt")).toBeFalse();
				expect(directoryExists("zip://" & missing & "!")).toBeFalse();
				expect(fileExists(missing)).toBeFalse();
			});

			it(title="the archive itself must be a local file", body=function() {
				var url = "zip://http://127.0.0.1:1/ldev4959-nope.zip!/a.txt";
				var threw = false;
				var exists = false;
				try {
					exists = fileExists(url);
				}
				catch (any e) {
					threw = true;
					expect(e.message contains "local file").toBeTrue(e.message);
				}
				expect(threw || !exists).toBeTrue("a non-local archive path must not be opened");
			});

			it(title="file:// still opens a local archive", body=function() {
				var zip = createArchive("fileuri", { "hello.txt": "hi" });
				var uri = "zip://file://" & zip & "!/hello.txt";
				expect(fileExists(uri)).toBeTrue();
				expect(fileRead(uri)).toBe("hi");
			});

			it(title="directories that only exist as a parent of an entry can be listed", body=function() {
				var zip = createArchive("implicit", { "dir/sub/a.txt": "A", "dir/b.txt": "B" });
				expect(directoryExists("zip://" & zip & "!/dir")).toBeTrue();
				expect(directoryExists("zip://" & zip & "!/dir/sub")).toBeTrue();
				expect(fileExists("zip://" & zip & "!/dir/sub/a.txt")).toBeTrue();
				var top = directoryList("zip://" & zip & "!/dir", false, "name");
				expect(arrayContainsNoCase(top, "sub")).toBeTrue();
				expect(arrayContainsNoCase(top, "b.txt")).toBeTrue();
				expect(fileRead("zip://" & zip & "!/dir/b.txt")).toBe("B");
			});

			it(title="writing an entry updates the archive and can be read back", body=function() {
				var zip = createArchive("write", { "old.txt": "old" });
				fileWrite("zip://" & zip & "!/new.txt", "new-content");
				// async sync waits a short interval; read after a brief pause if needed
				var content = "";
				var attempts = 0;
				while (attempts < 20) {
					if (fileExists("zip://" & zip & "!/new.txt")) {
						content = fileRead("zip://" & zip & "!/new.txt");
						if (content == "new-content") break;
					}
					sleep(50);
					attempts++;
				}
				expect(content).toBe("new-content");
				expect(fileRead("zip://" & zip & "!/old.txt")).toBe("old");
			});

			it(title="a missing entry is not created by a lookup", body=function() {
				var zip = createArchive("missingentry", { "kept.txt": "keep" });
				var before = fileInfo(zip).size;
				expect(fileExists("zip://" & zip & "!/nope.txt")).toBeFalse();
				expect(fileRead("zip://" & zip & "!/kept.txt")).toBe("keep");
				expect(fileInfo(zip).size).toBe(before);
			});

			it(title="entry names are resolved inside the extract cache", body=function() {
				var zip = variables.dir & "/outside-#uniqueName()#.zip";
				var marker = "ldev4959-outside-#uniqueName()#.txt";
				writeZipWithNames(zip, { "../#marker#": "outside", "ok.txt": "inside" });
				expect(fileExists("zip://" & zip & "!/ok.txt")).toBeTrue();
				expect(fileRead("zip://" & zip & "!/ok.txt")).toBe("inside");
				expect(fileExists(getDirectoryFromPath(zip) & marker)).toBeFalse();
				expect(fileExists(variables.dir & "/" & marker)).toBeFalse();
				// a lookup must not place a file next to the archive or the test folder
				expect(tempHasFile(marker)).toBeFalse();
			});

		});
	}

	private string function uniqueName() {
		return "ldev4959-" & replace(createUUID(), "-", "", "all");
	}

	private string function createArchive(required string label, required struct entries) {
		var zip = variables.dir & "/" & arguments.label & "-" & uniqueName() & ".zip";
		writeZipWithNames(zip, arguments.entries);
		return zip;
	}

	private void function writeZipWithNames(required string zip, required struct entries) {
		var fos = createObject("java", "java.io.FileOutputStream").init(arguments.zip);
		var zos = createObject("java", "java.util.zip.ZipOutputStream").init(fos);
		try {
			for (var name in arguments.entries) {
				var entry = createObject("java", "java.util.zip.ZipEntry").init(name);
				zos.putNextEntry(entry);
				var bytes = charsetDecode(toString(arguments.entries[name]), "utf-8");
				zos.write(bytes);
				zos.closeEntry();
			}
		}
		finally {
			zos.close();
		}
	}

	private boolean function tempHasFile(required string name) {
		if (!len(arguments.name)) return false;
		var tmp = getTempDirectory();
		var compress = tmp & "/compress";
		if (!directoryExists(compress)) return false;
		// only scan the zip extract cache, not the whole temp directory
		var found = directoryList(compress, true, "name");
		for (var n in found) {
			if (n == arguments.name) return true;
		}
		return false;
	}

}
