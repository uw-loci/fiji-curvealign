package sc.fiji.curvealign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;

import org.junit.Test;

public class RotationSupportTest {

	@Test
	public void rotationModelNormalizesStepsGesturesAndResets() {
		final RotationSupport.RotationModel model = new RotationSupport.RotationModel();
		assertEquals(0.0, model.getAngleDegrees(), 1e-9);
		assertEquals("0\u00B0", RotationSupport.formatDegrees(model.getAngleDegrees()));

		model.rotateRight90();
		assertEquals(90.0, model.getAngleDegrees(), 1e-9);

		model.rotateLeft90();
		model.rotateLeft90();
		assertEquals(270.0, model.getAngleDegrees(), 1e-9);
		assertEquals("270\u00B0", RotationSupport.formatDegrees(model.getAngleDegrees()));

		// macOS AppKit RotationEvent reports positive for CCW, negative for CW.
		model.reset();
		model.rotateByGesture(-15.0);
		assertEquals("Clockwise twist should increase clockwise screen angle", 15.0, model.getAngleDegrees(), 1e-9);
		model.rotateByGesture(20.0);
		assertEquals("Counter-clockwise twist should decrease screen angle", 355.0, model.getAngleDegrees(), 1e-9);

		model.reset();
		assertEquals(0.0, model.getAngleDegrees(), 1e-9);
	}

	@Test
	public void rotatedBoundsAndRightAngleChecksMatchGeometry() {
		final double[] b0 = RotationSupport.rotatedBounds(200, 100, 0.0);
		assertEquals(200.0, b0[0], 1e-9);
		assertEquals(100.0, b0[1], 1e-9);
		assertTrue(RotationSupport.isRightAngle(0.0));

		final double[] b90 = RotationSupport.rotatedBounds(200, 100, 90.0);
		assertEquals(100.0, b90[0], 1e-6);
		assertEquals(200.0, b90[1], 1e-6);
		assertTrue(RotationSupport.isRightAngle(90.0));
		assertTrue(RotationSupport.isRightAngle(270.0));

		final double[] b45 = RotationSupport.rotatedBounds(100, 100, 45.0);
		assertEquals(100.0 * Math.sqrt(2.0), b45[0], 1e-6);
		assertEquals(100.0 * Math.sqrt(2.0), b45[1], 1e-6);
		assertFalse(RotationSupport.isRightAngle(45.0));
	}

	@Test
	public void angularDeltaHandlesPiWrapAround() {
		final double cw = RotationSupport.angularDeltaDegrees(Math.toRadians(170.0), Math.toRadians(-170.0));
		assertEquals(20.0, cw, 1e-6);

		final double ccw = RotationSupport.angularDeltaDegrees(Math.toRadians(-170.0), Math.toRadians(170.0));
		assertEquals(-20.0, ccw, 1e-6);
	}

	@Test
	public void rotatedViewPositionKeepsCenterAndOffCenterTargetAnchored() {
		final Dimension extent = new Dimension(200, 200);
		// Centered on 400x400 image -> viewPos (100, 100). After 45 deg rotation, bounds ~566x566 -> centered at (183, 183).
		final Point centered = RotationSupport.rotatedViewPosition(
			new Point(100, 100), extent, 400, 400, 566, 566, 45.0);
		assertEquals(new Point(183, 183), centered);

		// Off-center target at (+50, 0) from center -> viewPos (150, 100). Rotate +90 CW -> target at (0, +50) -> viewPos (100, 150).
		final Point rotated = RotationSupport.rotatedViewPosition(
			new Point(150, 100), extent, 400, 400, 400, 400, 90.0);
		assertEquals(new Point(100, 150), rotated);
	}

	@Test
	public void altWheelRotatesWithoutScrollingAndLeavesZoomUnchanged() {
		final ZoomSupport.ZoomModel zoom = new ZoomSupport.ZoomModel(0.1, 16.0, 1.25);
		final RotationSupport.RotationModel rotation = new RotationSupport.RotationModel();
		final JScrollPane scrollPane = new JScrollPane(new JPanel());
		final AtomicInteger forwarded = new AtomicInteger();
		scrollPane.addMouseWheelListener(e -> forwarded.incrementAndGet());

		ZoomSupport.installWheelZoom(
			scrollPane, zoom, (factor, anchor) -> zoom.zoomByFactor(factor), rotation::rotateByWheel);

		final MouseWheelEvent altWheel = new MouseWheelEvent(
			scrollPane, MouseWheelEvent.MOUSE_WHEEL, System.currentTimeMillis(),
			InputEvent.ALT_DOWN_MASK, 10, 10, 0, false,
			MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, 1);
		scrollPane.dispatchEvent(altWheel);

		assertTrue(altWheel.isConsumed());
		assertEquals(0, forwarded.get());
		assertEquals(1.0, zoom.getZoom(), 1e-9);
		assertEquals(RotationSupport.WHEEL_STEP_DEGREES, rotation.getAngleDegrees(), 1e-9);
	}

	@Test
	public void spinDragClassifierSupportsSpinModeAltDragAndRightDrag() {
		final JPanel source = new JPanel();
		final MouseEvent plainLeft = mouse(source, InputEvent.BUTTON1_DOWN_MASK, MouseEvent.BUTTON1);
		final MouseEvent altLeft = mouse(source, InputEvent.BUTTON1_DOWN_MASK | InputEvent.ALT_DOWN_MASK, MouseEvent.BUTTON1);
		final MouseEvent rightDrag = mouse(source, InputEvent.BUTTON3_DOWN_MASK, MouseEvent.BUTTON3);

		assertFalse(RotationSupport.isSpinDragEvent(plainLeft, false));
		assertTrue(RotationSupport.isSpinDragEvent(plainLeft, true));
		assertTrue(RotationSupport.isSpinDragEvent(altLeft, false));
		assertTrue(RotationSupport.isSpinDragEvent(rightDrag, false));
	}

	@Test
	public void keyBindingsCoverCmdCtrlAndAltRotationShortcuts() {
		final JRootPane rootPane = new JRootPane();
		final ZoomSupport.ZoomModel zoom = new ZoomSupport.ZoomModel(0.1, 16.0, 1.25);
		final RotationSupport.RotationModel rotation = new RotationSupport.RotationModel();
		ZoomSupport.installKeyBindings(rootPane, zoom, null, rotation);

		final Object ctrlRight = rootPane.getInputMap(JPanel.WHEN_IN_FOCUSED_WINDOW)
			.get(KeyStroke.getKeyStroke(KeyEvent.VK_CLOSE_BRACKET, InputEvent.CTRL_DOWN_MASK));
		final Object cmdLeft = rootPane.getInputMap(JPanel.WHEN_IN_FOCUSED_WINDOW)
			.get(KeyStroke.getKeyStroke(KeyEvent.VK_OPEN_BRACKET, InputEvent.META_DOWN_MASK));
		final Object altRight = rootPane.getInputMap(JPanel.WHEN_IN_FOCUSED_WINDOW)
			.get(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, InputEvent.ALT_DOWN_MASK));
		final Object ctrlReset = rootPane.getInputMap(JPanel.WHEN_IN_FOCUSED_WINDOW)
			.get(KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.CTRL_DOWN_MASK));

		rootPane.getActionMap().get(ctrlRight).actionPerformed(null);
		assertEquals(90.0, rotation.getAngleDegrees(), 1e-9);

		rootPane.getActionMap().get(altRight).actionPerformed(null);
		assertEquals(105.0, rotation.getAngleDegrees(), 1e-9);

		rootPane.getActionMap().get(cmdLeft).actionPerformed(null);
		assertEquals(15.0, rotation.getAngleDegrees(), 1e-9);

		rootPane.getActionMap().get(ctrlReset).actionPerformed(null);
		assertEquals(0.0, rotation.getAngleDegrees(), 1e-9);
	}

	@Test
	public void imageViewResizesAndPaintsWhenRotatedAcrossTabs() {
		final ZoomSupport.ZoomModel zoom = new ZoomSupport.ZoomModel(0.1, 16.0, 1.25);
		final RotationSupport.RotationModel rotation = new RotationSupport.RotationModel();
		final BufferedImage image = new BufferedImage(120, 60, BufferedImage.TYPE_INT_ARGB);
		final ZoomSupport.ZoomableImageView viewA = new ZoomSupport.ZoomableImageView(image, zoom, rotation);
		final ZoomSupport.ZoomableImageView viewB = new ZoomSupport.ZoomableImageView(image, zoom, rotation);

		rotation.rotateRight90();
		assertEquals(new Dimension(60, 120), viewA.getComponent().getViewport().getView().getPreferredSize());
		assertEquals(new Dimension(60, 120), viewB.getComponent().getViewport().getView().getPreferredSize());

		// Ensure SpinIcon renders cleanly in headless mode for all kinds.
		final BufferedImage scratch = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
		final Graphics2D g2 = scratch.createGraphics();
		try {
			for (final RotationSupport.SpinIcon.Kind kind : RotationSupport.SpinIcon.Kind.values()) {
				new RotationSupport.SpinIcon(kind).paintIcon(new JPanel(), g2, 2, 2);
			}
		}
		finally {
			g2.dispose();
		}
	}

	private static MouseEvent mouse(final JPanel source, final int modifiers, final int button) {
		return new MouseEvent(
			source, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(),
			modifiers, 10, 10, 1, false, button);
	}
}
