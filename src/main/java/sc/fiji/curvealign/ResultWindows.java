package sc.fiji.curvealign;

import java.awt.BorderLayout;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

import net.imagej.Dataset;
import net.imagej.axis.Axes;
import net.imagej.axis.AxisType;
import net.imglib2.RandomAccess;
import net.imglib2.type.numeric.RealType;
import net.imglib2.type.numeric.integer.UnsignedByteType;

import org.scijava.table.GenericTable;

/**
 * One tabbed window for CurveAlign images and one for tables.
 * A null argument means that output was not requested or was not produced.
 */
final class ResultWindows {

	private ResultWindows() {}

	static void validateShownOutputs(
		final boolean showOverlay,
		final boolean showHeatmap,
		final boolean showReconstruction,
		final boolean showSummary,
		final boolean showFiberFeatures,
		final boolean showAngleHistogram,
		final boolean showHeatmapValues,
		final boolean showBoundarySummary,
		final boolean reconstructionAvailable,
		final boolean boundaryAvailable,
		final boolean saveAnalysisFiles)
	{
		final boolean requested = showOverlay || showHeatmap || showReconstruction ||
			showSummary || showFiberFeatures || showAngleHistogram ||
			showHeatmapValues || showBoundarySummary;
		final boolean visible = showOverlay || showHeatmap ||
			(showReconstruction && reconstructionAvailable) ||
			showSummary || showFiberFeatures || showAngleHistogram ||
			showHeatmapValues || (showBoundarySummary && boundaryAvailable);
		if (visible || saveAnalysisFiles) return;
		if (requested) {
			throw new IllegalArgumentException(
				"None of the selected outputs can be shown. Reconstruction requires fiber mode 0, " +
					"and the boundary summary requires a boundary mask.");
		}
		throw new IllegalArgumentException(
			"Choose at least one output to show, or turn on Save analysis files to disk.");
	}

	static List<String> imageTabNames(
		final boolean overlay,
		final boolean heatmap,
		final boolean reconstruction)
	{
		final List<String> names = new ArrayList<>();
		if (overlay) names.add("Overlay");
		if (heatmap) names.add("Heatmap");
		if (reconstruction) names.add("Reconstruction");
		return names;
	}

	static List<String> tableTabNames(
		final boolean summary,
		final boolean fiberFeatures,
		final boolean angleHistogram,
		final boolean heatmapValues,
		final boolean boundarySummary)
	{
		final List<String> names = new ArrayList<>();
		if (summary) names.add("Summary");
		if (fiberFeatures) names.add("Fiber features");
		if (angleHistogram) names.add("Angle histogram");
		if (heatmapValues) names.add("Heatmap values");
		if (boundarySummary) names.add("Boundary summary");
		return names;
	}

	static void showImages(
		final Dataset overlay,
		final Dataset heatmap,
		final Dataset reconstruction)
	{
		final List<String> names = new ArrayList<>();
		final List<JComponent> tabs = new ArrayList<>();
		addImage(names, tabs, "Overlay", overlay);
		addImage(names, tabs, "Heatmap", heatmap);
		addImage(names, tabs, "Reconstruction", reconstruction);
		show("CurveAlign images", names, tabs, 0);
	}

	static void showTables(
		final String summary,
		final GenericTable fiberFeatures,
		final GenericTable angleHistogram,
		final GenericTable heatmapValues,
		final GenericTable boundarySummary)
	{
		final List<String> names = new ArrayList<>();
		final List<JComponent> tabs = new ArrayList<>();
		if (summary != null) {
			names.add("Summary");
			final JTextArea text = new JTextArea(summary);
			text.setEditable(false);
			text.setLineWrap(true);
			text.setWrapStyleWord(true);
			tabs.add(new JScrollPane(text));
		}
		addTable(names, tabs, "Fiber features", fiberFeatures);
		addTable(names, tabs, "Angle histogram", angleHistogram);
		addTable(names, tabs, "Heatmap values", heatmapValues);
		addTable(names, tabs, "Boundary summary", boundarySummary);
		show("CurveAlign tables", names, tabs, 40);
	}

	private static void addImage(
		final List<String> names,
		final List<JComponent> tabs,
		final String title,
		final Dataset dataset)
	{
		if (dataset == null) return;
		names.add(title);
		final JLabel view = new JLabel(new ImageIcon(toBufferedImage(dataset)));
		view.setHorizontalAlignment(SwingConstants.CENTER);
		tabs.add(new JScrollPane(view));
	}

	private static void addTable(
		final List<String> names,
		final List<JComponent> tabs,
		final String title,
		final GenericTable table)
	{
		if (table == null) return;
		names.add(title);
		final String[] headers = new String[table.getColumnCount()];
		for (int column = 0; column < headers.length; column++) {
			headers[column] = table.getColumnHeader(column);
		}
		final DefaultTableModel model = new DefaultTableModel(headers, 0) {
			private static final long serialVersionUID = 1L;

			@Override
			public boolean isCellEditable(final int row, final int column) {
				return false;
			}
		};
		for (int row = 0; row < table.getRowCount(); row++) {
			final Object[] values = new Object[table.getColumnCount()];
			for (int column = 0; column < values.length; column++) {
				values[column] = displayValue(table.get(column, row));
			}
			model.addRow(values);
		}
		final JTable widget = new JTable(model);
		widget.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
		widget.setAutoCreateRowSorter(true);
		tabs.add(new JScrollPane(widget));
	}

	private static Object displayValue(final Object value) {
		if (value instanceof Double && !Double.isFinite((Double) value)) return "";
		return value;
	}

	static BufferedImage toBufferedImage(final Dataset dataset) {
		final int xAxis = axisIndex(dataset, Axes.X, 0);
		final int yAxis = axisIndex(dataset, Axes.Y, 1);
		final int width = (int) dataset.dimension(xAxis);
		final int height = (int) dataset.dimension(yAxis);
		final RandomAccess<RealType<?>> access = dataset.randomAccess();

		if (dataset.isRGBMerged() && dataset.numDimensions() >= 3) {
			final int channelAxis = axisIndex(dataset, Axes.CHANNEL, 2);
			if (dataset.dimension(channelAxis) < 3) {
				throw new IllegalArgumentException(
					"Expected at least 3 channels for RGB dataset, got dimensions " +
						Arrays.toString(dataset.dimensionsAsLongArray()) + ".");
			}
			final BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < height; y++) {
				access.setPosition(y, yAxis);
				for (int x = 0; x < width; x++) {
					access.setPosition(x, xAxis);
					access.setPosition(0, channelAxis);
					final int red = clampByte(access.get().getRealDouble());
					access.setPosition(1, channelAxis);
					final int green = clampByte(access.get().getRealDouble());
					access.setPosition(2, channelAxis);
					final int blue = clampByte(access.get().getRealDouble());
					image.setRGB(x, y, (0xff << 24) | (red << 16) | (green << 8) | blue);
				}
			}
			return image;
		}

		if (dataset.numDimensions() == 2) {
			final BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
			if (dataset.getType() instanceof UnsignedByteType) {
				for (int y = 0; y < height; y++) {
					access.setPosition(y, yAxis);
					for (int x = 0; x < width; x++) {
						access.setPosition(x, xAxis);
						final int gray = clampByte(access.get().getRealDouble());
						image.setRGB(x, y, (0xff << 24) | (gray << 16) | (gray << 8) | gray);
					}
				}
				return image;
			}
			double min = Double.POSITIVE_INFINITY;
			double max = Double.NEGATIVE_INFINITY;
			for (int y = 0; y < height; y++) {
				access.setPosition(y, yAxis);
				for (int x = 0; x < width; x++) {
					access.setPosition(x, xAxis);
					final double sample = access.get().getRealDouble();
					if (!Double.isFinite(sample)) continue;
					min = Math.min(min, sample);
					max = Math.max(max, sample);
				}
			}
			final double span = max > min ? max - min : 1.0;
			for (int y = 0; y < height; y++) {
				access.setPosition(y, yAxis);
				for (int x = 0; x < width; x++) {
					access.setPosition(x, xAxis);
					final double sample = access.get().getRealDouble();
					final int gray = Double.isFinite(sample)
						? clampByte(Math.round((sample - min) / span * 255.0)) : 0;
					image.setRGB(x, y, (0xff << 24) | (gray << 16) | (gray << 8) | gray);
				}
			}
			return image;
		}

		throw new IllegalArgumentException(
			"Cannot display a " + dataset.getType().getClass().getSimpleName() +
				" dataset (dimensions=" + Arrays.toString(dataset.dimensionsAsLongArray()) +
				", rgbMerged=" + dataset.isRGBMerged() + ").");
	}

	private static int axisIndex(final Dataset dataset, final AxisType axis, final int fallback) {
		final int index = dataset.dimensionIndex(axis);
		return index >= 0 ? index : fallback;
	}

	private static int clampByte(final double value) {
		if (!Double.isFinite(value) || value <= 0.0) return 0;
		if (value >= 255.0) return 255;
		return (int) Math.round(value);
	}

	private static void show(
		final String title,
		final List<String> names,
		final List<JComponent> tabs,
		final int offset)
	{
		if (tabs.isEmpty()) return;
		SwingUtilities.invokeLater(() -> {
			final JFrame frame = new JFrame(title);
			frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
			final JTabbedPane pane = new JTabbedPane();
			for (int i = 0; i < tabs.size(); i++) {
				pane.addTab(names.get(i), tabs.get(i));
			}
			frame.getContentPane().add(pane, BorderLayout.CENTER);
			frame.setSize(980, 760);
			frame.setLocationByPlatform(true);
			frame.setLocation(frame.getX() + offset, frame.getY() + offset);
			frame.setVisible(true);
		});
	}
}
