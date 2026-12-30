package sc.fiji.curvealign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apposed.appose.Appose;
import org.apposed.appose.Service;
import org.apposed.appose.Service.Task;
import org.apposed.appose.Service.TaskStatus;
import org.junit.Assume;
import org.junit.Test;
import org.scijava.table.GenericTable;

public class ResultTablesTest {

	@Test
	public void numericNullsBecomeNaNAndBigDecimalsBecomeDoubles() {
		final Map<String, Object> payload = payload(
			Arrays.asList("angle", "label"),
			Arrays.asList("double", "string"),
			Arrays.asList(
				Arrays.asList(new BigDecimal("1.5"), "inside"),
				Arrays.asList(null, null)));

		final GenericTable table = ResultTables.fromApposePayload(payload);

		assertEquals(2, table.getRowCount());
		assertEquals(2, table.getColumnCount());
		assertEquals("angle", table.getColumnHeader(0));
		assertEquals(1.5, (Double) table.get(0, 0), 0);
		assertTrue(Double.isNaN((Double) table.get(0, 1)));
		assertEquals("inside", table.get(1, 0));
		assertNull(table.get(1, 1));
	}

	@Test
	public void emptyRowsKeepHeaders() {
		final GenericTable table = ResultTables.fromApposePayload(payload(
			Arrays.asList("fiber_key"),
			Arrays.asList("double"),
			Arrays.asList()));

		assertEquals(0, table.getRowCount());
		assertEquals(1, table.getColumnCount());
		assertEquals("fiber_key", table.getColumnHeader(0));
	}

	@Test
	public void malformedPayloadIsRejected() {
		final Map<String, Object> payload = new HashMap<>();
		payload.put("columns", Arrays.asList("a"));
		payload.put("types", Arrays.asList("double", "string"));
		payload.put("data", Arrays.asList());
		try {
			ResultTables.fromApposePayload(payload);
			fail("Mismatched columns and types should fail");
		}
		catch (final IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("different lengths"));
		}

		try {
			ResultTables.fromApposePayload(payload(
				Arrays.asList("a"),
				Arrays.asList("double"),
				Arrays.asList(Arrays.asList("not-a-number"))));
			fail("A non-numeric double cell should fail");
		}
		catch (final IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("Expected a number"));
		}

		try {
			ResultTables.fromApposePayload("not a table");
			fail("A non-map payload should fail");
		}
		catch (final IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("must be a map"));
		}
	}

	@Test
	public void apposeDecodesNullNumbersAsNaN() throws Exception {
		final String environment = System.getProperty("curvealign.pythonEnvironment");
		Assume.assumeTrue(
			"Skipped unless run with -Dscijava.surefire.args=\"-Dcurvealign.pythonEnvironment=/path/to/.venv\"",
			environment != null && !environment.isBlank());
		try (Service python = Appose.wrap(new File(environment)).python()) {
			final Task task = python.task(
				"task.outputs['fiber_features'] = {" +
					"'columns': ['angle'], 'types': ['double'], 'data': [[1.5], [None]]}\n");
			task.start();
			task.waitFor();
			assertEquals(TaskStatus.COMPLETE, task.status);
			final GenericTable table = ResultTables.fromApposePayload(task.outputs.get("fiber_features"));
			assertEquals(1.5, (Double) table.get(0, 0), 0);
			assertTrue(Double.isNaN((Double) table.get(0, 1)));
		}
	}

	private static Map<String, Object> payload(final List<?> columns, final List<?> types, final List<?> data) {
		final Map<String, Object> payload = new HashMap<>();
		payload.put("columns", columns);
		payload.put("types", types);
		payload.put("data", data);
		return payload;
	}
}
