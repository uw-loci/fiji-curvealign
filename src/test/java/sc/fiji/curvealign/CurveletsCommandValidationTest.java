package sc.fiji.curvealign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;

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
	public void outputChoicesRoundTripThroughThePreferenceValue() {
		final ShownOutputs outputs = new ShownOutputs();
		outputs.overlay = false;
		outputs.heatmapValues = false;
		final ShownOutputs restored = new ShownOutputs();
		restored.read(outputs.write());
		assertFalse(restored.overlay);
		assertTrue(restored.heatmap);
		assertTrue(restored.reconstruction);
		assertFalse(restored.heatmapValues);
		assertTrue(restored.boundarySummary);
		restored.read("short");
		assertFalse(restored.overlay);
	}

	@Test
	public void hiddenOutputsAreOmittedFromTheTabNames() {
		assertEquals(Arrays.asList("Heatmap"), ResultWindows.imageTabNames(false, true, false));
		assertEquals(
			Arrays.asList("Summary", "Angle histogram"),
			ResultWindows.tableTabNames(true, false, true, false, false));
	}

	@Test
	public void nothingToShowRequiresSaving() {
		try {
			ResultWindows.validateShownOutputs(
				false, false, false, false, false, false, false, false, true, false, false);
			fail("No visible output and no save should fail");
		}
		catch (final IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("at least one output"));
		}
	}

	@Test
	public void unavailableSelectionsExplainWhatIsMissing() {
		try {
			ResultWindows.validateShownOutputs(
				false, false, true, false, false, false, false, true, false, false, false);
			fail("Reconstruction and boundary summary are unavailable in this mode");
		}
		catch (final IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("fiber mode 0"));
			assertTrue(expected.getMessage().contains("boundary mask"));
		}
	}

	@Test
	public void savingWithoutAVisibleOutputIsAllowed() {
		ResultWindows.validateShownOutputs(
			false, false, false, false, false, false, false, false, true, false, true);
	}

	@Test
	public void savingAcceptsAnExistingDirectory() throws Exception {
		final File directory = Files.createTempDirectory("curvealign-output").toFile();
		directory.deleteOnExit();
		CurveletsCommand.validateOutputDirectory(true, directory);
		assertTrue(directory.isDirectory());
	}
}
