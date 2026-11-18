package sc.fiji.curvealign;

import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.apposed.appose.Appose;
import org.apposed.appose.NDArray;
import org.apposed.appose.NDArray.DType;
import org.apposed.appose.NDArray.Shape;
import org.apposed.appose.NDArray.Shape.Order;
import org.apposed.appose.Service;
import org.apposed.appose.SharedMemory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.Assume;
import org.scijava.Context;

import net.imagej.Dataset;
import net.imagej.DatasetService;
import net.imagej.axis.Axes;
import net.imglib2.RandomAccess;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.basictypeaccess.nio.FloatBufferAccess;
import net.imglib2.type.numeric.RealType;

import static org.junit.Assert.*;

public class SharedOutputImagesTest {
	private Context context;
	private DatasetService datasets;

	@Before
	public void setUp() {
		context = new Context(DatasetService.class);
		datasets = context.service(DatasetService.class);
	}

	@After
	public void tearDown() {
		context.dispose();
	}

	@Test
	public void floatDatasetSharesPixelsAndReversesCOrderDimensions() {
		final RecordingMemory memory = new RecordingMemory(24);
		final NDArray array = array(DType.FLOAT32, Order.C_ORDER, memory, 2, 3);
		final ByteBuffer source = array.buffer();
		for (int i = 0; i < 6; i++) source.putFloat(i * 4, i + 1);
		try (SharedOutputImages outputs = scope(array)) {
			final Dataset result = outputs.floats("image", "Reconstruction", datasets);
			assertEquals(3, result.dimension(0));
			assertEquals(2, result.dimension(1));
			assertEquals(Axes.X, result.axis(0).type());
			assertEquals(Axes.Y, result.axis(1).type());
			assertEquals(6, pixel(result, 2, 1).getRealDouble(), 0);
			source.putFloat(20, 42);
			assertEquals(42, pixel(result, 2, 1).getRealDouble(), 0);
			pixel(result, 0, 1).setReal(-7);
			assertEquals(-7, source.getFloat(12), 0);
		}
		assertEquals(1, memory.closes.get());
	}

	@Test
	public void packedArgbUsesChannelViewsWithoutCopying() {
		final RecordingMemory memory = new RecordingMemory(24);
		final NDArray array = array(DType.UINT32, Order.C_ORDER, memory, 2, 3);
		final ByteBuffer source = array.buffer();
		source.putInt(20, 0xff123456);
		try (SharedOutputImages outputs = scope(array)) {
			final Dataset result = outputs.color("image", "Overlay", datasets);
			assertTrue(result.isRGBMerged());
			assertEquals(3, result.dimension(0));
			assertEquals(2, result.dimension(1));
			assertEquals(3, result.dimension(2));
			assertEquals(Axes.CHANNEL, result.axis(2).type());
			assertEquals(0x12, pixel(result, 2, 1, 0).getRealDouble(), 0);
			assertEquals(0x34, pixel(result, 2, 1, 1).getRealDouble(), 0);
			assertEquals(0x56, pixel(result, 2, 1, 2).getRealDouble(), 0);
			source.putInt(20, 0xffabcdef);
			assertEquals(0xcd, pixel(result, 2, 1, 1).getRealDouble(), 0);
			pixel(result, 2, 1, 2).setReal(0x78);
			assertEquals(0xffabcd78, source.getInt(20));
		}
	}

	@Test
	public void failureReleasesWrappedAndUnwrappedOutputs() {
		final RecordingMemory valid = new RecordingMemory(24);
		final RecordingMemory invalid = new RecordingMemory(24);
		final RecordingMemory unused = new RecordingMemory(24);
		final Map<String, Object> values = new HashMap<>();
		values.put("valid", array(DType.FLOAT32, Order.F_ORDER, valid, 3, 2));
		values.put("invalid", array(DType.FLOAT32, Order.F_ORDER, invalid, 3, 2));
		values.put("unused", array(DType.FLOAT32, Order.F_ORDER, unused, 3, 2));
		try (SharedOutputImages outputs = new SharedOutputImages(values)) {
			outputs.floats("valid", "valid", datasets);
			outputs.color("invalid", "invalid", datasets);
			fail("Wrong output dtype should fail");
		}
		catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("UINT32"));
		}
		assertEquals(1, valid.closes.get());
		assertEquals(1, invalid.closes.get());
		assertEquals(1, unused.closes.get());
	}

	@Test
	public void malformedShapeIsRejectedAndReleased() {
		final RecordingMemory memory = new RecordingMemory(24);
		try (SharedOutputImages outputs = scope(array(DType.FLOAT32, Order.C_ORDER, memory, 1, 2, 3))) {
			outputs.floats("image", "invalid", datasets);
			fail("Expected shape validation");
		}
		catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("2D"));
		}
		assertEquals(1, memory.closes.get());
	}

	@Test
	public void pixelsSurviveDatasetCollectionAndReleaseAfterLastBufferView() throws Exception {
		final RecordingMemory memory = new RecordingMemory(24);
		final java.util.concurrent.atomic.AtomicReference<WeakReference<Dataset>> reference =
			new java.util.concurrent.atomic.AtomicReference<>();
		final RandomAccess<?> access = retainedView(memory, reference);
		await(() -> reference.get().get() == null);
		assertEquals(0, memory.closes.get());
		access.setPosition(new long[] { 2, 1 });
		assertEquals(81, ((RealType<?>) access.get()).getRealDouble(), 0);
		Reference.reachabilityFence(access);
		// A separate scope drops the last view without relying on JIT local liveness.
	}

	@Test
	public void retainedStorageIsEventuallyCleanedAndUnusedOutputsCloseImmediately() throws Exception {
		final RecordingMemory memory = new RecordingMemory(24);
		createAndDropRetainedDataset(memory);
		await(() -> memory.closes.get() == 1);
		assertTrue(memory.unlink);
	}

	@Test
	public void detachedNioViewAlsoKeepsMappingAlive() throws Exception {
		final RecordingMemory memory = new RecordingMemory(24);
		final FloatBuffer view = retainedNioView(memory);
		for (int i = 0; i < 4; i++) { System.gc(); Thread.sleep(25); }
		assertEquals(0, memory.closes.get());
		assertEquals(19, view.get(5), 0);
		Reference.reachabilityFence(view);
	}

	@Test
	public void repeatedScopeCloseDoesNotReleaseRetainedPixels() {
		final RecordingMemory memory = new RecordingMemory(24);
		final SharedOutputImages outputs = scope(array(DType.FLOAT32, Order.F_ORDER, memory, 3, 2));
		final Dataset result = outputs.floats("image", "retained", datasets);
		outputs.retain();
		outputs.close();
		outputs.close();
		assertEquals(0, memory.closes.get());
		pixel(result, 1, 1).setReal(27);
		assertEquals(27, pixel(result, 1, 1).getRealDouble(), 0);
		Reference.reachabilityFence(result);
	}

	private FloatBuffer retainedNioView(final RecordingMemory memory) {
		try (SharedOutputImages outputs = scope(array(DType.FLOAT32, Order.F_ORDER, memory, 3, 2))) {
			final Dataset result = outputs.floats("image", "buffer view", datasets);
			pixel(result, 2, 1).setReal(19);
			final ArrayImg<?, ?> image = (ArrayImg<?, ?>) result.getImgPlus().getImg();
			final FloatBuffer buffer = ((FloatBufferAccess) image.update(null)).getCurrentStorageArray();
			outputs.retain();
			return buffer.duplicate();
		}
	}

	@Test
	public void pythonOutputsRemainReadableAfterWorkerCloses() throws Exception {
		final String environment = System.getProperty("curvealign.pythonEnvironment");
		Assume.assumeTrue("Set curvealign.pythonEnvironment for the Appose integration test", environment != null);
		final Dataset result;
		final Dataset color;
		try (Service python = Appose.wrap(environment).python()) {
			final Service.Task task = python.task(
				"from appose import NDArray\n" +
				"a = NDArray('float32', [2, 3])\n" +
				"a.ndarray()[:] = [[1, 2, 3], [4, 5, 6]]\n" +
				"task.outputs['image'] = a\n" +
				"c = NDArray('uint32', [2, 3])\n" +
				"c.ndarray()[:] = 0xff123456\n" +
				"task.outputs['color'] = c\n");
			try (SharedOutputImages outputs = new SharedOutputImages(task.outputs)) {
				task.waitFor();
				result = outputs.floats("image", "Python result", datasets);
				color = outputs.color("color", "Python color", datasets);
				outputs.retain();
			}
		}
		assertEquals(6, pixel(result, 2, 1).getRealDouble(), 0);
		assertEquals(0x34, pixel(color, 2, 1, 1).getRealDouble(), 0);
		System.gc();
		assertEquals(2, pixel(result, 1, 0).getRealDouble(), 0);
		Reference.reachabilityFence(result);
		Reference.reachabilityFence(color);
	}

	private RandomAccess<?> retainedView(final RecordingMemory memory,
		final java.util.concurrent.atomic.AtomicReference<WeakReference<Dataset>> reference)
	{
		try (SharedOutputImages outputs = scope(array(DType.FLOAT32, Order.F_ORDER, memory, 3, 2))) {
			final Dataset result = outputs.floats("image", "retained", datasets);
			pixel(result, 2, 1).setReal(81);
			reference.set(new WeakReference<>(result));
			outputs.retain();
			return result.getImgPlus().randomAccess();
		}
	}

	private void createAndDropRetainedDataset(final RecordingMemory memory) {
		final RecordingMemory unused = new RecordingMemory(24);
		final Map<String, Object> values = new HashMap<>();
		values.put("image", array(DType.FLOAT32, Order.C_ORDER, memory, 2, 3));
		values.put("unused", array(DType.FLOAT32, Order.C_ORDER, unused, 2, 3));
		try (SharedOutputImages outputs = new SharedOutputImages(values)) {
			final Dataset result = outputs.floats("image", "retained", datasets);
			outputs.retain();
			Reference.reachabilityFence(result);
		}
		assertEquals(1, unused.closes.get());
	}

	private static RealType<?> pixel(final Dataset dataset, final long... position) {
		final RandomAccess<?> access = dataset.getImgPlus().randomAccess();
		access.setPosition(position);
		return (RealType<?>) access.get();
	}

	private static NDArray array(final DType type, final Order order,
		final SharedMemory memory, final int... dimensions)
	{
		return new NDArray(type, new Shape(order, dimensions), memory);
	}

	private static SharedOutputImages scope(final NDArray array) {
		final Map<String, Object> values = new HashMap<>();
		values.put("image", array);
		return new SharedOutputImages(values);
	}

	private static void await(final java.util.function.BooleanSupplier condition) throws Exception {
		final long deadline = System.nanoTime() + 10_000_000_000L;
		while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
			System.gc();
			Thread.sleep(25);
		}
		assertTrue("Timed out waiting for storage collection/cleanup", condition.getAsBoolean());
	}

	private static final class RecordingMemory implements SharedMemory {
		private final SharedMemory delegate;
		private final AtomicInteger closes = new AtomicInteger();
		private boolean unlink;

		RecordingMemory(final long size) { delegate = SharedMemory.create(size); }
		@Override public String name() { return delegate.name(); }
		@Override public long rsize() { return delegate.rsize(); }
		@Override public long size() { return delegate.size(); }
		@Override public ByteBuffer buf(final long from, final long to) { return delegate.buf(from, to); }
		@Override public void unlinkOnClose(final boolean value) { unlink = value; delegate.unlinkOnClose(value); }
		@Override public void unlink() { delegate.unlink(); }
		@Override public void close() { closes.incrementAndGet(); delegate.close(); }
	}
}
