package sc.fiji.curvealign;

import java.util.List;
import java.util.Map;

import org.scijava.table.DefaultGenericTable;
import org.scijava.table.DoubleColumn;
import org.scijava.table.GenericColumn;
import org.scijava.table.GenericTable;

/**
 * Builds SciJava tables from the columnar payloads produced by run_curvealign.py.
 */
final class ResultTables {

	private ResultTables() {}

	static GenericTable fromApposePayload(final Object payload) {
		if (!(payload instanceof Map)) {
			throw new IllegalArgumentException("CurveAlign table payload must be a map of columns, types, and data.");
		}
		final Map<?, ?> map = (Map<?, ?>) payload;
		final List<?> columns = listField(map, "columns");
		final List<?> types = listField(map, "types");
		final List<?> data = listField(map, "data");
		if (columns.size() != types.size()) {
			throw new IllegalArgumentException(
				"Table columns and types have different lengths: " + columns.size() + " and " + types.size() + ".");
		}
		for (final Object rowObject : data) {
			if (!(rowObject instanceof List)) {
				throw new IllegalArgumentException("Each table row must be a list.");
			}
			if (((List<?>) rowObject).size() != columns.size()) {
				throw new IllegalArgumentException(
					"A table row has " + ((List<?>) rowObject).size() + " values; expected " + columns.size() + ".");
			}
		}

		final DefaultGenericTable table = new DefaultGenericTable();
		for (int column = 0; column < columns.size(); column++) {
			final String name = String.valueOf(columns.get(column));
			if ("double".equals(String.valueOf(types.get(column)))) {
				table.add(new DoubleColumn(name));
			}
			else {
				table.add(new GenericColumn(name));
			}
		}
		for (int row = 0; row < data.size(); row++) {
			final List<?> values = (List<?>) data.get(row);
			table.appendRow();
			for (int column = 0; column < values.size(); column++) {
				final Object value = values.get(column);
				if ("double".equals(String.valueOf(types.get(column)))) {
					table.set(column, row, doubleValue(value, nameOf(columns, column), row));
				}
				else {
					table.set(column, row, value == null ? null : String.valueOf(value));
				}
			}
		}
		return table;
	}

	private static List<?> listField(final Map<?, ?> map, final String key) {
		final Object value = map.get(key);
		if (!(value instanceof List)) {
			throw new IllegalArgumentException("CurveAlign table payload is missing a list field: " + key);
		}
		return (List<?>) value;
	}

	private static String nameOf(final List<?> columns, final int column) {
		final Object name = columns.get(column);
		return name == null ? "column " + column : String.valueOf(name);
	}

	private static double doubleValue(final Object value, final String column, final int row) {
		if (value == null) return Double.NaN;
		if (!(value instanceof Number)) {
			throw new IllegalArgumentException(
				"Expected a number in column " + column + " at row " + row + ", got " + value.getClass().getSimpleName() + ".");
		}
		return ((Number) value).doubleValue();
	}
}
