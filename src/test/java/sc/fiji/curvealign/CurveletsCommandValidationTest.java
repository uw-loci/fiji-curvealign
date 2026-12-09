package sc.fiji.curvealign;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.nio.file.Files;

import org.junit.Test;

public class CurveletsCommandValidationTest {

	@Test
	public void savingIsOptional() {
		CurveletsCommand.validateOutputDirectory(false, null);
	}

	@Test
	public void savingRequiresADirectory() {
		try {
			CurveletsCommand.validateOutputDirectory(true, null);
			fail("Saving without a directory should fail");
		}
		catch (final IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("output directory"));
		}
	}

	@Test
	public void savingAcceptsAnExistingDirectory() throws Exception {
		final File directory = Files.createTempDirectory("curvealign-output").toFile();
		directory.deleteOnExit();
		CurveletsCommand.validateOutputDirectory(true, directory);
		assertTrue(directory.isDirectory());
	}
}
