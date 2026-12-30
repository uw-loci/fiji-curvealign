package sc.fiji.curvealign;

import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Arc2D;
import java.awt.geom.Path2D;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.Icon;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/**
 * Shared rotation model, trackpad rotation gesture hook, cross-platform spin
 * controls (toolbar icons, drag-to-spin, Alt+wheel, keyboard shortcuts), and
 * rotated-bounds math for CurveAlign image windows.
 */
final class RotationSupport {

	static final double QUARTER_TURN_DEGREES = 90.0;
	static final double FINE_STEP_DEGREES = 15.0;
	static final double WHEEL_STEP_DEGREES = 5.0;
	private static final double RIGHT_ANGLE_EPSILON = 1e-4;

	private RotationSupport() {}

	static final class RotationModel {
		private double angleDegrees = 0.0;
		private boolean spinDragMode = false;
		private final List<DoubleConsumer> angleListeners = new ArrayList<>();
		private final List<Consumer<Boolean>> spinModeListeners = new ArrayList<>();

		double getAngleDegrees() {
			return angleDegrees;
		}

		boolean isSpinDragMode() {
			return spinDragMode;
		}

		void addListener(final DoubleConsumer listener) {
			angleListeners.add(listener);
		}

		void addSpinModeListener(final Consumer<Boolean> listener) {
			spinModeListeners.add(listener);
		}

		void setAngleDegrees(final double requested) {
			if (!Double.isFinite(requested)) return;
			final double normalized = normalizeDegrees(requested);
			if (Math.abs(normalized - angleDegrees) < 1e-9) return;
			angleDegrees = normalized;
			for (final DoubleConsumer listener : angleListeners) {
				listener.accept(angleDegrees);
			}
		}

		void setSpinDragMode(final boolean enabled) {
			if (spinDragMode == enabled) return;
			spinDragMode = enabled;
			for (final Consumer<Boolean> listener : spinModeListeners) {
				listener.accept(spinDragMode);
			}
		}

		void rotateBy(final double deltaDegrees) {
			if (!Double.isFinite(deltaDegrees) || deltaDegrees == 0.0) return;
			setAngleDegrees(angleDegrees + deltaDegrees);
		}

		/**
		 * Applies a macOS {@code RotationEvent.getRotation()} delta. AppKit reports
		 * positive degrees for counter-clockwise twists, whereas screen rotation is
		 * positive clockwise, so the sign is negated.
		 */
		void rotateByGesture(final double appleRotationDegrees) {
			if (!Double.isFinite(appleRotationDegrees) || appleRotationDegrees == 0.0) return;
			rotateBy(-appleRotationDegrees);
		}

		void rotateByWheel(final double preciseWheelRotation) {
			if (!Double.isFinite(preciseWheelRotation) || preciseWheelRotation == 0.0) return;
			rotateBy(preciseWheelRotation * WHEEL_STEP_DEGREES);
		}

		void rotateLeft90() {
			rotateBy(-QUARTER_TURN_DEGREES);
		}

		void rotateRight90() {
			rotateBy(QUARTER_TURN_DEGREES);
		}

		void reset() {
			setAngleDegrees(0.0);
		}
	}

	static double normalizeDegrees(final double degrees) {
		double normalized = degrees % 360.0;
		if (normalized < 0.0) normalized += 360.0;
		if (normalized >= 360.0 - 1e-9 || Math.abs(normalized) < 1e-9) {
			return 0.0;
		}
		return normalized;
	}

	static String formatDegrees(final double angleDegrees) {
		final long rounded = Math.round(normalizeDegrees(angleDegrees)) % 360L;
		return rounded + "\u00B0";
	}

	static boolean isRightAngle(final double angleDegrees) {
		final double mod90 = normalizeDegrees(angleDegrees) % 90.0;
		return mod90 < RIGHT_ANGLE_EPSILON || Math.abs(mod90 - 90.0) < RIGHT_ANGLE_EPSILON;
	}

	/**
	 * Returns {@code [width, height]} of the axis-aligned bounding box of a
	 * {@code width x height} image rotated by {@code angleDegrees}.
	 */
	static double[] rotatedBounds(final int width, final int height, final double angleDegrees) {
		if (width <= 0 || height <= 0) return new double[] { 0.0, 0.0 };
		final double radians = Math.toRadians(angleDegrees);
		final double cos = Math.abs(Math.cos(radians));
		final double sin = Math.abs(Math.sin(radians));
		return new double[] {
			width * cos + height * sin,
			width * sin + height * cos
		};
	}

	static Dimension scaledRotatedSize(
		final int width,
		final int height,
		final double angleDegrees,
		final double zoom)
	{
		final double[] bounds = rotatedBounds(width, height, angleDegrees);
		return new Dimension(
			Math.max(1, (int) Math.round(bounds[0] * zoom)),
			Math.max(1, (int) Math.round(bounds[1] * zoom)));
	}

	/**
	 * Computes the shortest signed angular delta in degrees from {@code fromRad} to
	 * {@code toRad}, normalized to {@code (-180, 180]}.
	 */
	static double angularDeltaDegrees(final double fromRad, final double toRad) {
		double delta = toRad - fromRad;
		while (delta > Math.PI) delta -= 2.0 * Math.PI;
		while (delta <= -Math.PI) delta += 2.0 * Math.PI;
		return Math.toDegrees(delta);
	}

	/**
	 * Keeps the viewport centered on the same image point when the image rotates
	 * by {@code deltaDegrees} and its bounding box changes size.
	 */
	static Point rotatedViewPosition(
		final Point oldViewPos,
		final Dimension extent,
		final int oldScaledW,
		final int oldScaledH,
		final int newScaledW,
		final int newScaledH,
		final double deltaDegrees)
	{
		final int maxX = Math.max(0, newScaledW - extent.width);
		final int maxY = Math.max(0, newScaledH - extent.height);
		if (maxX == 0 && maxY == 0) return new Point(0, 0);

		final double oldCanvasW = Math.max(extent.width, oldScaledW);
		final double oldCanvasH = Math.max(extent.height, oldScaledH);
		final double dx = (oldViewPos.x + extent.width / 2.0) - oldCanvasW / 2.0;
		final double dy = (oldViewPos.y + extent.height / 2.0) - oldCanvasH / 2.0;

		final double radians = Math.toRadians(deltaDegrees);
		final double cos = Math.cos(radians);
		final double sin = Math.sin(radians);
		final double rotatedDx = dx * cos - dy * sin;
		final double rotatedDy = dx * sin + dy * cos;

		final double newCanvasW = Math.max(extent.width, newScaledW);
		final double newCanvasH = Math.max(extent.height, newScaledH);
		final long desiredX = Math.round(newCanvasW / 2.0 + rotatedDx - extent.width / 2.0);
		final long desiredY = Math.round(newCanvasH / 2.0 + rotatedDy - extent.height / 2.0);

		return new Point(
			(int) Math.max(0L, Math.min(maxX, desiredX)),
			(int) Math.max(0L, Math.min(maxY, desiredY)));
	}

	static boolean isRotateWheelEvent(final MouseWheelEvent event) {
		return event.isAltDown() && !event.isControlDown() && !event.isMetaDown();
	}

	static boolean isSpinDragEvent(final MouseEvent event, final boolean spinDragMode) {
		if (SwingUtilities.isRightMouseButton(event)) return true;
		return SwingUtilities.isLeftMouseButton(event) && (spinDragMode || event.isAltDown());
	}

	static void addToolbarControls(final JPanel bar, final RotationModel model) {
		final JSeparator separator = new JSeparator(SwingConstants.VERTICAL);
		separator.setPreferredSize(new Dimension(2, 20));
		bar.add(separator);

		final JButton leftButton = new JButton(new SpinIcon(SpinIcon.Kind.CCW));
		leftButton.setFocusable(false);
		leftButton.setToolTipText("Rotate 90\u00B0 counter-clockwise (Cmd/Ctrl [)");
		leftButton.addActionListener(e -> model.rotateLeft90());

		final JButton rightButton = new JButton(new SpinIcon(SpinIcon.Kind.CW));
		rightButton.setFocusable(false);
		rightButton.setToolTipText("Rotate 90\u00B0 clockwise (Cmd/Ctrl ])");
		rightButton.addActionListener(e -> model.rotateRight90());

		final JToggleButton spinToggle = new JToggleButton("Spin", new SpinIcon(SpinIcon.Kind.SPIN), model.isSpinDragMode());
		spinToggle.setFocusable(false);
		spinToggle.setToolTipText(
			"Drag on the image to spin freely (or Alt+drag / right-drag / Alt+scroll anytime)");
		spinToggle.addActionListener(e -> model.setSpinDragMode(spinToggle.isSelected()));

		final JButton angleResetButton = new JButton(formatDegrees(model.getAngleDegrees()));
		angleResetButton.setFocusable(false);
		angleResetButton.setToolTipText("Reset rotation to 0\u00B0 (Cmd/Ctrl R)");
		angleResetButton.addActionListener(e -> model.reset());

		bar.add(leftButton);
		bar.add(rightButton);
		bar.add(spinToggle);
		bar.add(angleResetButton);

		model.addListener(deg -> angleResetButton.setText(formatDegrees(deg)));
		model.addSpinModeListener(spinToggle::setSelected);
	}

	static void installKeyBindings(final JRootPane rootPane, final RotationModel model) {
		final InputMap inputMap = rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
		final ActionMap actionMap = rootPane.getActionMap();

		final int[] modifiers = {
			InputEvent.CTRL_DOWN_MASK,
			InputEvent.META_DOWN_MASK
		};
		for (final int mod : modifiers) {
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_OPEN_BRACKET, mod), "curvealign.rotateLeft90");
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_CLOSE_BRACKET, mod), "curvealign.rotateRight90");
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_R, mod), "curvealign.rotateReset");
		}
		inputMap.put(
			KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, InputEvent.ALT_DOWN_MASK),
			"curvealign.rotateLeftFine");
		inputMap.put(
			KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, InputEvent.ALT_DOWN_MASK),
			"curvealign.rotateRightFine");

		actionMap.put("curvealign.rotateLeft90", new AbstractAction() {
			private static final long serialVersionUID = 1L;
			@Override
			public void actionPerformed(final ActionEvent e) {
				model.rotateLeft90();
			}
		});
		actionMap.put("curvealign.rotateRight90", new AbstractAction() {
			private static final long serialVersionUID = 1L;
			@Override
			public void actionPerformed(final ActionEvent e) {
				model.rotateRight90();
			}
		});
		actionMap.put("curvealign.rotateLeftFine", new AbstractAction() {
			private static final long serialVersionUID = 1L;
			@Override
			public void actionPerformed(final ActionEvent e) {
				model.rotateBy(-FINE_STEP_DEGREES);
			}
		});
		actionMap.put("curvealign.rotateRightFine", new AbstractAction() {
			private static final long serialVersionUID = 1L;
			@Override
			public void actionPerformed(final ActionEvent e) {
				model.rotateBy(FINE_STEP_DEGREES);
			}
		});
		actionMap.put("curvealign.rotateReset", new AbstractAction() {
			private static final long serialVersionUID = 1L;
			@Override
			public void actionPerformed(final ActionEvent e) {
				model.reset();
			}
		});
	}

	/**
	 * Reflectively registers a macOS trackpad {@code RotationListener} when the JVM
	 * permits access to {@code com.apple.eawt.event}. Degrades cleanly on Windows,
	 * Linux, or restricted JVMs.
	 */
	static boolean installRotationGesture(
		final JScrollPane scrollPane,
		final DoubleConsumer appleRotationConsumer)
	{
		try {
			final Class<?> utilitiesClass = Class.forName("com.apple.eawt.event.GestureUtilities");
			final Class<?> gestureListenerClass = Class.forName("com.apple.eawt.event.GestureListener");
			final Class<?> rotationListenerClass = Class.forName("com.apple.eawt.event.RotationListener");
			final Method addMethod = utilitiesClass.getMethod(
				"addGestureListenerTo", JComponent.class, gestureListenerClass);

			final Object proxy = Proxy.newProxyInstance(
				rotationListenerClass.getClassLoader(),
				new Class<?>[] { rotationListenerClass },
				(ignored, method, args) -> {
					if ("rotate".equals(method.getName()) && args != null && args.length == 1 && args[0] != null) {
						final double rotation = (Double) args[0].getClass()
							.getMethod("getRotation").invoke(args[0]);
						if (Double.isFinite(rotation) && rotation != 0.0) {
							appleRotationConsumer.accept(rotation);
						}
					}
					return null;
				});
			addMethod.invoke(null, scrollPane, proxy);
			return true;
		}
		catch (final ReflectiveOperationException | SecurityException | LinkageError unavailable) {
			return false;
		}
	}

	/**
	 * Crisp vector circular-arrow icon rendered via Java2D so it looks identical
	 * across macOS, Windows, and Linux Look &amp; Feels without font-glyph issues.
	 */
	static final class SpinIcon implements Icon {

		enum Kind { CCW, CW, SPIN }

		private static final int SIZE = 14;
		private final Kind kind;

		SpinIcon(final Kind kind) {
			this.kind = kind;
		}

		@Override
		public int getIconWidth() {
			return SIZE;
		}

		@Override
		public int getIconHeight() {
			return SIZE;
		}

		@Override
		public void paintIcon(final Component c, final Graphics g, final int x, final int y) {
			final Graphics2D g2 = (Graphics2D) g.create();
			try {
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g2.setColor(c != null ? c.getForeground() : java.awt.Color.DARK_GRAY);
				g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

				final double pad = 2.0;
				final double diameter = SIZE - 2.0 * pad;
				final double cx = x + SIZE / 2.0;
				final double cy = y + SIZE / 2.0;
				final double r = diameter / 2.0;

				if (kind == Kind.CCW) {
					// Open arc ending near top-left, pointing counter-clockwise.
					g2.draw(new Arc2D.Double(x + pad, y + pad, diameter, diameter, 135.0, -270.0, Arc2D.OPEN));
					drawArrowHead(g2, cx, cy, r, 135.0, true);
				}
				else if (kind == Kind.CW) {
					// Open arc ending near top-right, pointing clockwise.
					g2.draw(new Arc2D.Double(x + pad, y + pad, diameter, diameter, 45.0, 270.0, Arc2D.OPEN));
					drawArrowHead(g2, cx, cy, r, 45.0, false);
				}
				else {
					// Dual opposing circular arrows for free-spin mode.
					g2.draw(new Arc2D.Double(x + pad, y + pad, diameter, diameter, 30.0, 130.0, Arc2D.OPEN));
					drawArrowHead(g2, cx, cy, r, 30.0, false);
					g2.draw(new Arc2D.Double(x + pad, y + pad, diameter, diameter, 210.0, 130.0, Arc2D.OPEN));
					drawArrowHead(g2, cx, cy, r, 210.0, false);
				}
			}
			finally {
				g2.dispose();
			}
		}

		/**
		 * Draws a small filled triangle arrowhead at {@code arcAngleDegrees} (Java2D
		 * Arc2D convention: 0° east, 90° north) pointing along the circle tangent.
		 */
		private static void drawArrowHead(
			final Graphics2D g2,
			final double cx,
			final double cy,
			final double radius,
			final double arcAngleDegrees,
			final boolean ccw)
		{
			final double rad = Math.toRadians(arcAngleDegrees);
			final double tipX = cx + radius * Math.cos(rad);
			final double tipY = cy - radius * Math.sin(rad);

			// Tangent vector in screen coordinates (x right, y down).
			final double dir = ccw ? 1.0 : -1.0;
			final double tx = -Math.sin(rad) * dir;
			final double ty = -Math.cos(rad) * dir;
			// Outward normal.
			final double nx = Math.cos(rad);
			final double ny = -Math.sin(rad);

			final double headLen = 3.6;
			final double headHalfW = 2.2;
			final Path2D.Double arrow = new Path2D.Double();
			arrow.moveTo(tipX + tx * 0.8, tipY + ty * 0.8);
			arrow.lineTo(tipX - tx * headLen + nx * headHalfW, tipY - ty * headLen + ny * headHalfW);
			arrow.lineTo(tipX - tx * headLen - nx * headHalfW, tipY - ty * headLen - ny * headHalfW);
			arrow.closePath();
			g2.fill(arrow);
		}
	}
}
