package sc.fiji.curvealign;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Font;
import java.awt.event.InputEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.table.DefaultTableModel;

import org.junit.Test;

public class ZoomSupportTest {

	@Test
	public void zoomModelClampsStepsAndResets() {
		final ZoomSupport.ZoomModel model = new ZoomSupport.ZoomModel(0.5, 2.0, 1.5);
		assertEquals(1.0, model.getZoom(), 1e-9);

		model.zoomIn();
		assertEquals(1.5, model.getZoom(), 1e-9);
		model.zoomIn();
		assertEquals(2.0, model.getZoom(), 1e-9);

		model.zoomOut();
		model.zoomOut();
		model.zoomOut();
		model.zoomOut();
		assertEquals(0.5, model.getZoom(), 1e-9);

		model.reset();
		assertEquals(1.0, model.getZoom(), 1e-9);
		assertEquals("100%", ZoomSupport.formatPercent(model.getZoom()));
	}

	@Test
	public void wheelAndMagnificationDirectionsMatchExpectedSign() {
		final ZoomSupport.ZoomModel model = new ZoomSupport.ZoomModel(0.1, 16.0, 1.25);

		model.zoomByWheel(-1.0);
		assertTrue("Scrolling up should zoom in", model.getZoom() > 1.0);

		model.reset();
		model.zoomByWheel(1.0);
		assertTrue("Scrolling down should zoom out", model.getZoom() < 1.0);

		model.reset();
		model.zoomByMagnification(0.25);
		assertEquals(1.25, model.getZoom(), 1e-9);
		model.zoomByMagnification(-0.2);
		assertEquals(1.0, model.getZoom(), 1e-9);
	}

	@Test
	public void zoomWheelClassifierRespectsModifiersAndSideScrollToggle() {
		final JPanel source = new JPanel();
		final MouseWheelEvent plain = wheel(source, 0);
		final MouseWheelEvent ctrl = wheel(source, InputEvent.CTRL_DOWN_MASK);
		final MouseWheelEvent cmd = wheel(source, InputEvent.META_DOWN_MASK);
		final MouseWheelEvent shift = wheel(source, InputEvent.SHIFT_DOWN_MASK);

		assertFalse(ZoomSupport.isZoomWheelEvent(plain, true));
		assertTrue(ZoomSupport.isZoomWheelEvent(ctrl, false));
		assertTrue(ZoomSupport.isZoomWheelEvent(cmd, false));
		assertTrue(ZoomSupport.isZoomWheelEvent(shift, true));
		assertFalse(ZoomSupport.isZoomWheelEvent(shift, false));
	}

	@Test
	public void wheelZoomConsumesZoomEventsAndForwardsPlainScrollEvents() {
		final ZoomSupport.ZoomModel model = new ZoomSupport.ZoomModel(0.1, 16.0, 1.25);
		final JScrollPane scrollPane = new JScrollPane(new JPanel());
		final AtomicInteger forwarded = new AtomicInteger();
		scrollPane.addMouseWheelListener(e -> forwarded.incrementAndGet());

		ZoomSupport.installWheelZoom(scrollPane, model, (factor, anchor) -> model.zoomByFactor(factor));

		final MouseWheelEvent zoomEvent = wheel(scrollPane, InputEvent.META_DOWN_MASK);
		scrollPane.dispatchEvent(zoomEvent);
		assertTrue(zoomEvent.isConsumed());
		assertEquals("Zoom wheel event should not trigger scrolling", 0, forwarded.get());
		assertTrue(model.getZoom() > 1.0);

		final MouseWheelEvent plainEvent = wheel(scrollPane, 0);
		scrollPane.dispatchEvent(plainEvent);
		assertEquals("Plain wheel event should still scroll", 1, forwarded.get());
	}

	@Test
	public void keyBindingsCoverCmdAndCtrlZoomShortcuts() {
		final JRootPane rootPane = new JRootPane();
		final ZoomSupport.ZoomModel model = new ZoomSupport.ZoomModel(0.1, 16.0, 1.25);
		final AtomicInteger fitCount = new AtomicInteger();
		ZoomSupport.installKeyBindings(rootPane, model, fitCount::incrementAndGet);

		final Object cmdIn = rootPane.getInputMap(JPanel.WHEN_IN_FOCUSED_WINDOW)
			.get(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_EQUALS, InputEvent.META_DOWN_MASK));
		final Object ctrlOut = rootPane.getInputMap(JPanel.WHEN_IN_FOCUSED_WINDOW)
			.get(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_MINUS, InputEvent.CTRL_DOWN_MASK));
		final Object ctrlReset = rootPane.getInputMap(JPanel.WHEN_IN_FOCUSED_WINDOW)
			.get(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_0, InputEvent.CTRL_DOWN_MASK));
		final Object cmdFit = rootPane.getInputMap(JPanel.WHEN_IN_FOCUSED_WINDOW)
			.get(KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_9, InputEvent.META_DOWN_MASK));

		rootPane.getActionMap().get(cmdIn).actionPerformed(null);
		assertEquals(1.25, model.getZoom(), 1e-9);

		rootPane.getActionMap().get(ctrlOut).actionPerformed(null);
		assertEquals(1.0, model.getZoom(), 1e-9);

		model.setZoom(2.0);
		rootPane.getActionMap().get(ctrlReset).actionPerformed(null);
		assertEquals(1.0, model.getZoom(), 1e-9);

		rootPane.getActionMap().get(cmdFit).actionPerformed(null);
		assertEquals(1, fitCount.get());
	}

	@Test
	public void fitZoomAndAnchorMathPreserveFocusPoint() {
		assertEquals(0.5, ZoomSupport.computeFitZoom(1000, 500, 500, 500, 0.1, 16.0), 1e-9);

		// Center pixel (250) under viewport anchor (100) at 1x -> at 2x sits at imageCoord*2 = 500 -> viewPos 400
		final int nextPos = ZoomSupport.anchoredViewPosition(150, 100, 0, 1.0, 0, 2.0, 1024, 200);
		assertEquals(400, nextPos);
	}

	@Test
	public void tableAndTextViewsScaleWithoutDriftWhenReset() {
		final ZoomSupport.ZoomModel model = new ZoomSupport.ZoomModel(0.5, 4.0, 1.25);

		final JTextArea text = new JTextArea("Fibers: 10");
		text.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
		new ZoomSupport.ZoomableTextView(text, model);

		final JTable table = new JTable(new DefaultTableModel(new Object[][] { { 1.0, 2.0 } }, new Object[] { "a", "b" }));
		table.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
		table.setRowHeight(16);
		table.getColumnModel().getColumn(0).setPreferredWidth(80);
		new ZoomSupport.ZoomableTableView(table, model);

		model.setZoom(2.0);
		assertEquals(24.0f, text.getFont().getSize2D(), 1e-3f);
		assertEquals(24.0f, table.getFont().getSize2D(), 1e-3f);
		assertEquals(32, table.getRowHeight());
		assertEquals(160, table.getColumnModel().getColumn(0).getPreferredWidth());

		model.reset();
		assertEquals(12.0f, text.getFont().getSize2D(), 1e-3f);
		assertEquals(12.0f, table.getFont().getSize2D(), 1e-3f);
		assertEquals(16, table.getRowHeight());
		assertEquals(80, table.getColumnModel().getColumn(0).getPreferredWidth());
	}

	@Test
	public void imageViewResizesPreferredDimensionWithZoom() {
		final ZoomSupport.ZoomModel model = new ZoomSupport.ZoomModel(0.1, 16.0, 1.25);
		final BufferedImage image = new BufferedImage(100, 80, BufferedImage.TYPE_INT_ARGB);
		final ZoomSupport.ZoomableImageView view = new ZoomSupport.ZoomableImageView(image, model);

		model.setZoom(2.5);
		assertEquals(250, view.getComponent().getViewport().getView().getPreferredSize().width);
		assertEquals(200, view.getComponent().getViewport().getView().getPreferredSize().height);
	}

	private static MouseWheelEvent wheel(final JPanel source, final int modifiers) {
		return new MouseWheelEvent(
			source,
			MouseWheelEvent.MOUSE_WHEEL,
			System.currentTimeMillis(),
			modifiers,
			10, 10,
			0, false,
			MouseWheelEvent.WHEEL_UNIT_SCROLL,
			1,
			-1);
	}

	private static MouseWheelEvent wheel(final JScrollPane source, final int modifiers) {
		return new MouseWheelEvent(
			source,
			MouseWheelEvent.MOUSE_WHEEL,
			System.currentTimeMillis(),
			modifiers,
			10, 10,
			0, false,
			MouseWheelEvent.WHEEL_UNIT_SCROLL,
			1,
			-1);
	}
}
