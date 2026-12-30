package sc.fiji.curvealign;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.MouseWheelListener;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.DoubleConsumer;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumnModel;

/**
 * Shared zoom model, input bindings (keyboard, wheel/side-scroll, trackpad pinch),
 * toolbar, and zoomable image/table/text views for CurveAlign result windows.
 */
final class ZoomSupport {

	static final double MIN_IMAGE_ZOOM = 0.1;
	static final double MAX_IMAGE_ZOOM = 16.0;
	static final double IMAGE_STEP_FACTOR = 1.25;

	static final double MIN_TABLE_ZOOM = 0.5;
	static final double MAX_TABLE_ZOOM = 4.0;
	static final double TABLE_STEP_FACTOR = 1.15;

	private static final double WHEEL_ZOOM_SENSITIVITY = 0.12;

	private ZoomSupport() {}

	static final class ZoomModel {
		private final double minZoom;
		private final double maxZoom;
		private final double stepFactor;
		private double zoom = 1.0;
		private boolean sideScrollZooms = true;
		private final List<DoubleConsumer> listeners = new ArrayList<>();

		ZoomModel(final double minZoom, final double maxZoom, final double stepFactor) {
			if (minZoom <= 0.0 || maxZoom < minZoom || stepFactor <= 1.0) {
				throw new IllegalArgumentException(
					"Invalid zoom bounds: min=" + minZoom + ", max=" + maxZoom + ", step=" + stepFactor);
			}
			this.minZoom = minZoom;
			this.maxZoom = maxZoom;
			this.stepFactor = stepFactor;
		}

		double getZoom() {
			return zoom;
		}

		double getMinZoom() {
			return minZoom;
		}

		double getMaxZoom() {
			return maxZoom;
		}

		boolean isSideScrollZooms() {
			return sideScrollZooms;
		}

		void setSideScrollZooms(final boolean enabled) {
			this.sideScrollZooms = enabled;
		}

		void addListener(final DoubleConsumer listener) {
			listeners.add(listener);
		}

		void setZoom(final double requested) {
			if (!Double.isFinite(requested) || requested <= 0.0) return;
			final double clamped = Math.max(minZoom, Math.min(maxZoom, requested));
			if (Math.abs(clamped - zoom) < 1e-9) return;
			zoom = clamped;
			for (final DoubleConsumer listener : listeners) {
				listener.accept(zoom);
			}
		}

		void zoomIn() {
			setZoom(zoom * stepFactor);
		}

		void zoomOut() {
			setZoom(zoom / stepFactor);
		}

		void reset() {
			setZoom(1.0);
		}

		void zoomByFactor(final double factor) {
			if (!Double.isFinite(factor) || factor <= 0.0) return;
			setZoom(zoom * factor);
		}

		void zoomByWheel(final double preciseRotation) {
			if (!Double.isFinite(preciseRotation) || preciseRotation == 0.0) return;
			zoomByFactor(wheelZoomFactor(preciseRotation));
		}

		void zoomByMagnification(final double magnification) {
			if (!Double.isFinite(magnification) || magnification == 0.0) return;
			final double factor = 1.0 + magnification;
			if (factor > 0.0) zoomByFactor(factor);
		}
	}

	static double wheelZoomFactor(final double preciseRotation) {
		return Math.exp(-preciseRotation * WHEEL_ZOOM_SENSITIVITY);
	}

	static boolean isZoomWheelEvent(final MouseWheelEvent event, final boolean sideScrollZooms) {
		return event.isControlDown() || event.isMetaDown() ||
			(sideScrollZooms && event.isShiftDown());
	}

	static String formatPercent(final double zoom) {
		return Math.round(zoom * 100.0) + "%";
	}

	static double computeFitZoom(
		final int imageWidth,
		final int imageHeight,
		final int viewportWidth,
		final int viewportHeight,
		final double minZoom,
		final double maxZoom)
	{
		return computeFitZoom(
			(double) imageWidth, (double) imageHeight,
			viewportWidth, viewportHeight, minZoom, maxZoom);
	}

	static double computeFitZoom(
		final double contentWidth,
		final double contentHeight,
		final int viewportWidth,
		final int viewportHeight,
		final double minZoom,
		final double maxZoom)
	{
		if (contentWidth <= 0.0 || contentHeight <= 0.0 || viewportWidth <= 0 || viewportHeight <= 0) {
			return 1.0;
		}
		final double scale = Math.min(
			viewportWidth / contentWidth,
			viewportHeight / contentHeight);
		return Math.max(minZoom, Math.min(maxZoom, scale));
	}

	static int anchoredViewPosition(
		final int oldViewPos,
		final int anchorInViewport,
		final int oldOffset,
		final double oldZoom,
		final int newOffset,
		final double newZoom,
		final int newContentSize,
		final int viewportSize)
	{
		final int maxPos = Math.max(0, newContentSize - viewportSize);
		if (maxPos == 0 || oldZoom <= 0.0) return 0;
		final double imageCoord = (oldViewPos + anchorInViewport - oldOffset) / oldZoom;
		final long desired = Math.round(imageCoord * newZoom + newOffset - anchorInViewport);
		return (int) Math.max(0L, Math.min(maxPos, desired));
	}

	static JPanel createToolbar(final ZoomModel model, final Runnable fitAction) {
		return createToolbar(model, fitAction, null);
	}

	static JPanel createToolbar(
		final ZoomModel model,
		final Runnable fitAction,
		final RotationSupport.RotationModel rotationModel)
	{
		final JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
		final Color divider = UIManager.getColor("Separator.foreground");
		bar.setBorder(BorderFactory.createMatteBorder(
			0, 0, 1, 0, divider != null ? divider : Color.LIGHT_GRAY));

		final JButton outButton = new JButton("-");
		outButton.setFocusable(false);
		outButton.setToolTipText("Zoom out (Cmd/Ctrl -)");
		outButton.addActionListener(e -> model.zoomOut());

		final JButton resetButton = new JButton(formatPercent(model.getZoom()));
		resetButton.setFocusable(false);
		resetButton.setToolTipText("Reset zoom to 100% (Cmd/Ctrl 0)");
		resetButton.addActionListener(e -> model.reset());

		final JButton inButton = new JButton("+");
		inButton.setFocusable(false);
		inButton.setToolTipText("Zoom in (Cmd/Ctrl +)");
		inButton.addActionListener(e -> model.zoomIn());

		bar.add(outButton);
		bar.add(resetButton);
		bar.add(inButton);

		if (fitAction != null) {
			final JButton fitButton = new JButton("Fit");
			fitButton.setFocusable(false);
			fitButton.setToolTipText("Fit image to window (Cmd/Ctrl 9)");
			fitButton.addActionListener(e -> fitAction.run());
			bar.add(fitButton);
		}

		final JCheckBox sideScrollBox = new JCheckBox("Side-scroll zooms", model.isSideScrollZooms());
		sideScrollBox.setFocusable(false);
		sideScrollBox.setToolTipText(
			"Zoom with horizontal/side mouse scroll wheel (Shift+scroll). Uncheck to scroll horizontally.");
		sideScrollBox.addActionListener(e -> model.setSideScrollZooms(sideScrollBox.isSelected()));
		bar.add(sideScrollBox);

		if (rotationModel != null) {
			RotationSupport.addToolbarControls(bar, rotationModel);
		}

		model.addListener(z -> resetButton.setText(formatPercent(z)));
		return bar;
	}

	static void installKeyBindings(
		final JRootPane rootPane,
		final ZoomModel model,
		final Runnable fitAction)
	{
		installKeyBindings(rootPane, model, fitAction, null);
	}

	static void installKeyBindings(
		final JRootPane rootPane,
		final ZoomModel model,
		final Runnable fitAction,
		final RotationSupport.RotationModel rotationModel)
	{
		final InputMap inputMap = rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
		final ActionMap actionMap = rootPane.getActionMap();

		final int[] modifiers = {
			InputEvent.CTRL_DOWN_MASK,
			InputEvent.META_DOWN_MASK
		};
		for (final int mod : modifiers) {
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, mod), "curvealign.zoomIn");
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, mod | InputEvent.SHIFT_DOWN_MASK), "curvealign.zoomIn");
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, mod), "curvealign.zoomIn");
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_PLUS, mod | InputEvent.SHIFT_DOWN_MASK), "curvealign.zoomIn");
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ADD, mod), "curvealign.zoomIn");

			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, mod), "curvealign.zoomOut");
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, mod | InputEvent.SHIFT_DOWN_MASK), "curvealign.zoomOut");
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_SUBTRACT, mod), "curvealign.zoomOut");

			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_0, mod), "curvealign.zoomReset");
			inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_NUMPAD0, mod), "curvealign.zoomReset");

			if (fitAction != null) {
				inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_9, mod), "curvealign.zoomFit");
				inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_NUMPAD9, mod), "curvealign.zoomFit");
			}
		}

		actionMap.put("curvealign.zoomIn", new AbstractAction() {
			private static final long serialVersionUID = 1L;
			@Override
			public void actionPerformed(final ActionEvent e) {
				model.zoomIn();
			}
		});
		actionMap.put("curvealign.zoomOut", new AbstractAction() {
			private static final long serialVersionUID = 1L;
			@Override
			public void actionPerformed(final ActionEvent e) {
				model.zoomOut();
			}
		});
		actionMap.put("curvealign.zoomReset", new AbstractAction() {
			private static final long serialVersionUID = 1L;
			@Override
			public void actionPerformed(final ActionEvent e) {
				model.reset();
			}
		});
		if (fitAction != null) {
			actionMap.put("curvealign.zoomFit", new AbstractAction() {
				private static final long serialVersionUID = 1L;
				@Override
				public void actionPerformed(final ActionEvent e) {
					fitAction.run();
				}
			});
		}
		if (rotationModel != null) {
			RotationSupport.installKeyBindings(rootPane, rotationModel);
		}
	}

	/**
	 * Replaces {@code scrollPane}'s existing wheel listeners with a single delegating
	 * listener because {@code BasicScrollPaneUI} ignores {@code event.isConsumed()}.
	 */
	static void installWheelZoom(
		final JScrollPane scrollPane,
		final ZoomModel model,
		final BiConsumer<Double, Point> factorZoomAtViewportPoint)
	{
		installWheelZoom(scrollPane, model, factorZoomAtViewportPoint, null);
	}

	static void installWheelZoom(
		final JScrollPane scrollPane,
		final ZoomModel model,
		final BiConsumer<Double, Point> factorZoomAtViewportPoint,
		final DoubleConsumer rotateByWheel)
	{
		final MouseWheelListener[] existing = scrollPane.getMouseWheelListeners();
		for (final MouseWheelListener listener : existing) {
			scrollPane.removeMouseWheelListener(listener);
		}
		scrollPane.addMouseWheelListener(event -> {
			if (isZoomWheelEvent(event, model.isSideScrollZooms())) {
				double rotation = event.getPreciseWheelRotation();
				if (rotation == 0.0) rotation = event.getWheelRotation();
				if (rotation != 0.0) {
					final Point anchor = SwingUtilities.convertPoint(
						event.getComponent(), event.getPoint(), scrollPane.getViewport());
					factorZoomAtViewportPoint.accept(wheelZoomFactor(rotation), anchor);
				}
				event.consume();
				return;
			}
			if (rotateByWheel != null && RotationSupport.isRotateWheelEvent(event)) {
				double rotation = event.getPreciseWheelRotation();
				if (rotation == 0.0) rotation = event.getWheelRotation();
				if (rotation != 0.0) {
					rotateByWheel.accept(rotation);
				}
				event.consume();
				return;
			}
			for (final MouseWheelListener listener : existing) {
				listener.mouseWheelMoved(event);
			}
		});
	}

	/**
	 * Reflectively registers a macOS trackpad {@code MagnificationListener} when the JVM
	 * permits access to {@code com.apple.eawt.event}. Degrades cleanly otherwise;
	 * Windows/Linux trackpad pinch arrives as Ctrl+MouseWheel via {@link #installWheelZoom}.
	 */
	static boolean installPinchGesture(
		final JScrollPane scrollPane,
		final BiConsumer<Double, Point> factorZoomAtViewportPoint)
	{
		try {
			final Class<?> utilitiesClass = Class.forName("com.apple.eawt.event.GestureUtilities");
			final Class<?> gestureListenerClass = Class.forName("com.apple.eawt.event.GestureListener");
			final Class<?> magnificationListenerClass = Class.forName("com.apple.eawt.event.MagnificationListener");
			final Method addMethod = utilitiesClass.getMethod(
				"addGestureListenerTo", JComponent.class, gestureListenerClass);

			final Object proxy = Proxy.newProxyInstance(
				magnificationListenerClass.getClassLoader(),
				new Class<?>[] { magnificationListenerClass },
				(ignored, method, args) -> {
					if ("magnify".equals(method.getName()) && args != null && args.length == 1 && args[0] != null) {
						final double magnification = (Double) args[0].getClass()
							.getMethod("getMagnification").invoke(args[0]);
						final double factor = 1.0 + magnification;
						if (Double.isFinite(factor) && factor > 0.0 && magnification != 0.0) {
							final Point mouse = scrollPane.getViewport().getMousePosition();
							factorZoomAtViewportPoint.accept(factor, mouse);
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

	static final class ZoomableImageView {
		private final BufferedImage image;
		private final ZoomModel model;
		private final RotationSupport.RotationModel rotationModel;
		private final ImageCanvasPanel canvas;
		private final JScrollPane scrollPane;
		private Point pendingAnchor;

		ZoomableImageView(final BufferedImage image, final ZoomModel model) {
			this(image, model, new RotationSupport.RotationModel());
		}

		ZoomableImageView(
			final BufferedImage image,
			final ZoomModel model,
			final RotationSupport.RotationModel rotationModel)
		{
			this.image = image;
			this.model = model;
			this.rotationModel = rotationModel;
			this.canvas = new ImageCanvasPanel(image);
			this.scrollPane = new JScrollPane(canvas);
			installDragInteraction();
			installWheelZoom(scrollPane, model, this::zoomAtAnchor, rotationModel::rotateByWheel);
			installPinchGesture(scrollPane, this::zoomAtAnchor);
			RotationSupport.installRotationGesture(scrollPane, rotationModel::rotateByGesture);
			model.addListener(this::applyZoom);
			rotationModel.addListener(this::applyRotation);
			rotationModel.addSpinModeListener(this::updateCursorForMode);
		}

		JScrollPane getComponent() {
			return scrollPane;
		}

		void fitToViewport() {
			final Dimension extent = scrollPane.getViewport().getExtentSize();
			final double[] bounds = RotationSupport.rotatedBounds(
				image.getWidth(), image.getHeight(), rotationModel.getAngleDegrees());
			final double fit = computeFitZoom(
				bounds[0], bounds[1],
				extent.width, extent.height,
				model.getMinZoom(), model.getMaxZoom());
			model.setZoom(fit);
		}

		private void zoomAtAnchor(final double factor, final Point anchorInViewport) {
			pendingAnchor = anchorInViewport;
			try {
				model.zoomByFactor(factor);
			}
			finally {
				pendingAnchor = null;
			}
		}

		private void applyZoom(final double newZoom) {
			final JViewport viewport = scrollPane.getViewport();
			final Dimension extent = viewport.getExtentSize();
			final Point oldPos = viewport.getViewPosition();
			final double oldZoom = canvas.getZoom();
			final double angle = canvas.getAngleDegrees();
			final Dimension oldScaled = RotationSupport.scaledRotatedSize(
				image.getWidth(), image.getHeight(), angle, oldZoom);
			final int oldOffsetX = Math.max(0, (Math.max(extent.width, oldScaled.width) - oldScaled.width) / 2);
			final int oldOffsetY = Math.max(0, (Math.max(extent.height, oldScaled.height) - oldScaled.height) / 2);

			final Point anchor = pendingAnchor != null
				? pendingAnchor
				: new Point(extent.width / 2, extent.height / 2);

			canvas.setZoom(newZoom);
			final Dimension newScaled = RotationSupport.scaledRotatedSize(
				image.getWidth(), image.getHeight(), angle, newZoom);
			final int newOffsetX = Math.max(0, (Math.max(extent.width, newScaled.width) - newScaled.width) / 2);
			final int newOffsetY = Math.max(0, (Math.max(extent.height, newScaled.height) - newScaled.height) / 2);

			final int newX = anchoredViewPosition(
				oldPos.x, anchor.x, oldOffsetX, oldZoom, newOffsetX, newZoom, newScaled.width, extent.width);
			final int newY = anchoredViewPosition(
				oldPos.y, anchor.y, oldOffsetY, oldZoom, newOffsetY, newZoom, newScaled.height, extent.height);

			canvas.revalidate();
			viewport.setViewPosition(new Point(newX, newY));
			canvas.repaint();
		}

		private void applyRotation(final double newAngle) {
			final JViewport viewport = scrollPane.getViewport();
			final Dimension extent = viewport.getExtentSize();
			final Point oldPos = viewport.getViewPosition();
			final double zoom = canvas.getZoom();
			final double oldAngle = canvas.getAngleDegrees();
			final Dimension oldScaled = RotationSupport.scaledRotatedSize(
				image.getWidth(), image.getHeight(), oldAngle, zoom);

			canvas.setAngleDegrees(newAngle);
			final Dimension newScaled = RotationSupport.scaledRotatedSize(
				image.getWidth(), image.getHeight(), newAngle, zoom);
			final Point newPos = RotationSupport.rotatedViewPosition(
				oldPos, extent,
				oldScaled.width, oldScaled.height,
				newScaled.width, newScaled.height,
				newAngle - oldAngle);

			canvas.revalidate();
			viewport.setViewPosition(newPos);
			canvas.repaint();
		}

		private void updateCursorForMode(final boolean spinMode) {
			canvas.setCursor(spinMode
				? Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR)
				: Cursor.getDefaultCursor());
		}

		private void installDragInteraction() {
			final MouseAdapter interaction = new MouseAdapter() {
				private boolean spinning;
				private double spinCenterScreenX;
				private double spinCenterScreenY;
				private double lastSpinAngleRad;
				private Point panStartOnScreen;
				private Point viewStart;

				@Override
				public void mousePressed(final MouseEvent e) {
					if (RotationSupport.isSpinDragEvent(e, rotationModel.isSpinDragMode())) {
						final JViewport viewport = scrollPane.getViewport();
						final Point vpScreen = viewport.getLocationOnScreen();
						final Dimension extent = viewport.getExtentSize();
						spinCenterScreenX = vpScreen.x + extent.width / 2.0;
						spinCenterScreenY = vpScreen.y + extent.height / 2.0;
						final Point mouse = e.getLocationOnScreen();
						lastSpinAngleRad = Math.atan2(mouse.y - spinCenterScreenY, mouse.x - spinCenterScreenX);
						spinning = true;
						canvas.setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
						return;
					}
					if (!SwingUtilities.isLeftMouseButton(e)) return;
					panStartOnScreen = e.getLocationOnScreen();
					viewStart = scrollPane.getViewport().getViewPosition();
					canvas.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
				}

				@Override
				public void mouseDragged(final MouseEvent e) {
					if (spinning) {
						final Point now = e.getLocationOnScreen();
						final double dx = now.x - spinCenterScreenX;
						final double dy = now.y - spinCenterScreenY;
						if (Math.hypot(dx, dy) < 4.0) return;
						final double angleRad = Math.atan2(dy, dx);
						final double deltaDeg = RotationSupport.angularDeltaDegrees(lastSpinAngleRad, angleRad);
						lastSpinAngleRad = angleRad;
						rotationModel.rotateBy(deltaDeg);
						return;
					}
					if (panStartOnScreen == null || viewStart == null) return;
					final Point now = e.getLocationOnScreen();
					final JViewport viewport = scrollPane.getViewport();
					final Dimension extent = viewport.getExtentSize();
					final Dimension viewSize = canvas.getPreferredSize();
					final int maxX = Math.max(0, viewSize.width - extent.width);
					final int maxY = Math.max(0, viewSize.height - extent.height);
					final int nextX = Math.max(0, Math.min(maxX, viewStart.x - (now.x - panStartOnScreen.x)));
					final int nextY = Math.max(0, Math.min(maxY, viewStart.y - (now.y - panStartOnScreen.y)));
					viewport.setViewPosition(new Point(nextX, nextY));
				}

				@Override
				public void mouseReleased(final MouseEvent e) {
					spinning = false;
					panStartOnScreen = null;
					viewStart = null;
					updateCursorForMode(rotationModel.isSpinDragMode());
				}
			};
			canvas.addMouseListener(interaction);
			canvas.addMouseMotionListener(interaction);
		}
	}

	private static final class ImageCanvasPanel extends JPanel {
		private static final long serialVersionUID = 1L;
		private final BufferedImage image;
		private double zoom = 1.0;
		private double angleDegrees = 0.0;

		ImageCanvasPanel(final BufferedImage image) {
			this.image = image;
		}

		double getZoom() {
			return zoom;
		}

		void setZoom(final double zoom) {
			this.zoom = zoom;
		}

		double getAngleDegrees() {
			return angleDegrees;
		}

		void setAngleDegrees(final double angleDegrees) {
			this.angleDegrees = angleDegrees;
		}

		@Override
		public Dimension getPreferredSize() {
			return RotationSupport.scaledRotatedSize(
				image.getWidth(), image.getHeight(), angleDegrees, zoom);
		}

		@Override
		protected void paintComponent(final Graphics graphics) {
			super.paintComponent(graphics);
			final Graphics2D g2 = (Graphics2D) graphics.create();
			try {
				final boolean rightAngle = RotationSupport.isRightAngle(angleDegrees);
				final Object interpolation = zoom >= 2.0 && rightAngle
					? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
					: RenderingHints.VALUE_INTERPOLATION_BILINEAR;
				g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
				if (!rightAngle) {
					g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				}
				g2.translate(getWidth() / 2.0, getHeight() / 2.0);
				if (angleDegrees != 0.0) {
					g2.rotate(Math.toRadians(angleDegrees));
				}
				g2.scale(zoom, zoom);
				g2.translate(-image.getWidth() / 2.0, -image.getHeight() / 2.0);
				g2.drawImage(image, 0, 0, null);
			}
			finally {
				g2.dispose();
			}
		}
	}

	static final class ZoomableTableView {
		private final JTable table;
		private final JScrollPane scrollPane;
		private final Font baseCellFont;
		private final Font baseHeaderFont;
		private final int baseRowHeight;
		private final int[] baseColumnWidths;

		ZoomableTableView(final JTable table, final ZoomModel model) {
			this.table = table;
			this.scrollPane = new JScrollPane(table);
			this.baseCellFont = table.getFont();
			final JTableHeader header = table.getTableHeader();
			this.baseHeaderFont = header != null ? header.getFont() : table.getFont();
			this.baseRowHeight = Math.max(1, table.getRowHeight());
			final TableColumnModel columns = table.getColumnModel();
			this.baseColumnWidths = new int[columns.getColumnCount()];
			for (int i = 0; i < baseColumnWidths.length; i++) {
				baseColumnWidths[i] = Math.max(1, columns.getColumn(i).getPreferredWidth());
			}
			installWheelZoom(scrollPane, model, (factor, anchor) -> model.zoomByFactor(factor));
			installPinchGesture(scrollPane, (factor, anchor) -> model.zoomByFactor(factor));
			model.addListener(this::applyZoom);
		}

		JScrollPane getComponent() {
			return scrollPane;
		}

		void applyZoom(final double zoom) {
			if (baseCellFont != null) {
				table.setFont(baseCellFont.deriveFont((float) Math.max(6.0, baseCellFont.getSize2D() * zoom)));
			}
			final JTableHeader header = table.getTableHeader();
			if (header != null && baseHeaderFont != null) {
				header.setFont(baseHeaderFont.deriveFont((float) Math.max(6.0, baseHeaderFont.getSize2D() * zoom)));
				header.revalidate();
				header.repaint();
			}
			table.setRowHeight(Math.max(12, (int) Math.round(baseRowHeight * zoom)));
			final TableColumnModel columns = table.getColumnModel();
			for (int i = 0; i < baseColumnWidths.length && i < columns.getColumnCount(); i++) {
				columns.getColumn(i).setPreferredWidth(Math.max(24, (int) Math.round(baseColumnWidths[i] * zoom)));
			}
			table.revalidate();
			table.repaint();
		}
	}

	static final class ZoomableTextView {
		private final JTextArea textArea;
		private final JScrollPane scrollPane;
		private final Font baseFont;

		ZoomableTextView(final JTextArea textArea, final ZoomModel model) {
			this.textArea = textArea;
			this.scrollPane = new JScrollPane(textArea);
			this.baseFont = textArea.getFont();
			installWheelZoom(scrollPane, model, (factor, anchor) -> model.zoomByFactor(factor));
			installPinchGesture(scrollPane, (factor, anchor) -> model.zoomByFactor(factor));
			model.addListener(this::applyZoom);
		}

		JScrollPane getComponent() {
			return scrollPane;
		}

		void applyZoom(final double zoom) {
			if (baseFont != null) {
				textArea.setFont(baseFont.deriveFont((float) Math.max(6.0, baseFont.getSize2D() * zoom)));
				textArea.revalidate();
				textArea.repaint();
			}
		}
	}
}
