package sc.fiji.curvealign;

import java.awt.BorderLayout;
import java.awt.GridLayout;

import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JPanel;
import javax.swing.event.ChangeEvent;
import javax.swing.event.ChangeListener;

import org.scijava.Priority;
import org.scijava.plugin.Plugin;
import org.scijava.ui.swing.widget.SwingInputWidget;
import org.scijava.widget.InputWidget;
import org.scijava.widget.WidgetModel;

/**
 * Two columns of output checkboxes. An empty parameter label makes this row span the dialog.
 */
@Plugin(type = InputWidget.class, priority = Priority.HIGH)
public class ShownOutputsWidget extends SwingInputWidget<ShownOutputs> implements ChangeListener {

	private final JCheckBox overlay = box("Overlay", null);
	private final JCheckBox heatmap = box("Heatmap", null);
	private final JCheckBox reconstruction = box("Reconstruction", "Available for fiber mode 0 (curvelets).");
	private final JCheckBox summary = box("Summary", null);
	private final JCheckBox fiberFeatures = box("Fiber features", null);
	private final JCheckBox angleHistogram = box("Angle histogram", null);
	private final JCheckBox heatmapValues = box("Heatmap values", null);
	private final JCheckBox boundarySummary = box("Boundary summary", "Available when Use boundary mask is enabled.");
	private boolean refreshing;

	@Override
	public void set(final WidgetModel model) {
		super.set(model);
		final JPanel columns = new JPanel(new GridLayout(1, 2, 24, 0));
		columns.add(column("Images", overlay, heatmap, reconstruction));
		columns.add(column("Tables", summary, fiberFeatures, angleHistogram, heatmapValues, boundarySummary));
		getComponent().setLayout(new BorderLayout());
		getComponent().add(columns, BorderLayout.CENTER);
		refreshWidget();
		for (final JCheckBox box : boxes()) {
			box.addChangeListener(this);
		}
	}

	@Override
	public ShownOutputs getValue() {
		final ShownOutputs value = new ShownOutputs();
		value.overlay = overlay.isSelected();
		value.heatmap = heatmap.isSelected();
		value.reconstruction = reconstruction.isSelected();
		value.summary = summary.isSelected();
		value.fiberFeatures = fiberFeatures.isSelected();
		value.angleHistogram = angleHistogram.isSelected();
		value.heatmapValues = heatmapValues.isSelected();
		value.boundarySummary = boundarySummary.isSelected();
		return value;
	}

	@Override
	public void doRefresh() {
		final Object current = get().getValue();
		final ShownOutputs value = current instanceof ShownOutputs ? (ShownOutputs) current : new ShownOutputs();
		refreshing = true;
		try {
			overlay.setSelected(value.overlay);
			heatmap.setSelected(value.heatmap);
			reconstruction.setSelected(value.reconstruction);
			summary.setSelected(value.summary);
			fiberFeatures.setSelected(value.fiberFeatures);
			angleHistogram.setSelected(value.angleHistogram);
			heatmapValues.setSelected(value.heatmapValues);
			boundarySummary.setSelected(value.boundarySummary);
		}
		finally {
			refreshing = false;
		}
	}

	@Override
	public boolean supports(final WidgetModel model) {
		return super.supports(model) && model.isType(ShownOutputs.class);
	}

	@Override
	public boolean isLabeled() {
		return false;
	}

	@Override
	public void stateChanged(final ChangeEvent event) {
		if (!refreshing) updateModel();
	}

	private JCheckBox[] boxes() {
		return new JCheckBox[] {
			overlay, heatmap, reconstruction, summary, fiberFeatures, angleHistogram, heatmapValues, boundarySummary
		};
	}

	private static JPanel column(final String title, final JCheckBox... boxes) {
		final JPanel panel = new JPanel(new GridLayout(0, 1));
		panel.setBorder(BorderFactory.createTitledBorder(title));
		for (final JCheckBox box : boxes) {
			panel.add(box);
		}
		return panel;
	}

	private static JCheckBox box(final String label, final String tip) {
		final JCheckBox box = new JCheckBox(label);
		if (tip != null) box.setToolTipText(tip);
		return box;
	}
}
