package sc.fiji.curvealign;

/**
 * Which CurveAlign results to open. Images are the left column and tables are the right.
 * {@link #write()} is the preference value, eight 1/0 flags in that same order.
 */
public final class ShownOutputs {

	static final String PREFERENCE_KEY = "shownOutputs";

	public boolean overlay = true;
	public boolean heatmap = true;
	public boolean reconstruction = true;
	public boolean summary = true;
	public boolean fiberFeatures = true;
	public boolean angleHistogram = true;
	public boolean heatmapValues = true;
	public boolean boundarySummary = true;

	public String write() {
		return bit(overlay) + bit(heatmap) + bit(reconstruction) + bit(summary) +
			bit(fiberFeatures) + bit(angleHistogram) + bit(heatmapValues) + bit(boundarySummary);
	}

	public void read(final String saved) {
		if (saved == null || saved.length() != 8) return;
		overlay = flag(saved, 0);
		heatmap = flag(saved, 1);
		reconstruction = flag(saved, 2);
		summary = flag(saved, 3);
		fiberFeatures = flag(saved, 4);
		angleHistogram = flag(saved, 5);
		heatmapValues = flag(saved, 6);
		boundarySummary = flag(saved, 7);
	}

	private static String bit(final boolean value) {
		return value ? "1" : "0";
	}

	private static boolean flag(final String saved, final int index) {
		return saved.charAt(index) == '1';
	}
}
