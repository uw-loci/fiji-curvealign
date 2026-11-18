package sc.fiji.curvealign;

import java.lang.ref.Cleaner;
import java.lang.ref.Reference;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import org.apposed.appose.NDArray;
import org.apposed.appose.NDArray.DType;

import net.imagej.Dataset;
import net.imagej.DatasetService;
import net.imagej.ImgPlus;
import net.imagej.axis.Axes;
import net.imagej.axis.AxisType;
import net.imglib2.appose.NDArrays;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.type.NativeType;
import net.imglib2.type.numeric.ARGBType;
import net.imglib2.type.numeric.real.FloatType;

/**
 * Takes ownership of Python output arrays and exposes them as zero-copy datasets.
 * Call retain() only after all results have been wrapped successfully. Otherwise
 * close() rolls back every output, including arrays that have not been wrapped.
 */
final class SharedOutputImages implements AutoCloseable {
	private static final Cleaner CLEANER = Cleaner.create();

	private final Map<String, Object> outputs;
	private final Map<NDArray, Cleaner.Cleanable> wrapped = new IdentityHashMap<>();
	private boolean retained;
	private boolean closed;

	SharedOutputImages(final Map<String, Object> outputs) {
		// Keep the live task map so failure/partial-task outputs are cleaned too.
		this.outputs = outputs;
	}

	Dataset color(final String key, final String name, final DatasetService datasets) {
		return wrap(key, name, datasets, DType.UINT32, new ARGBType());
	}

	Dataset floats(final String key, final String name, final DatasetService datasets) {
		return wrap(key, name, datasets, DType.FLOAT32, new FloatType());
	}

	private <T extends NativeType<T>> Dataset wrap(final String key,
		final String name, final DatasetService datasets, final DType dtype, final T type)
	{
		if (closed || retained) throw new IllegalStateException("Output scope is no longer writable");
		final Object value = outputs.get(key);
		if (!(value instanceof NDArray)) {
			throw new IllegalArgumentException("Missing or invalid CurveAlign output: " + key);
		}
		final NDArray array = (NDArray) value;
		if (array.dType() != dtype || array.shape().length() != 2) {
			throw new IllegalArgumentException("Expected a 2D " + dtype + " output: " + key);
		}
		for (final int size : array.shape().toIntArray()) {
			if (size <= 0) throw new IllegalArgumentException("Empty output: " + key);
		}
		if (wrapped.containsKey(array)) {
			throw new IllegalArgumentException("Output array was already wrapped: " + key);
		}

		final ByteBuffer buffer = array.buffer();
		// Attach cleanup to the original direct ByteBuffer, not to the Dataset or
		// ArrayImg. NIO typed buffers, slices and duplicates retain this storage,
		// including when an ImgLib2 cursor/view outlives its originating dataset.
		// The cleanup action must not capture the buffer or a pixel wrapper.
		final Cleaner.Cleanable cleanup = CLEANER.register(buffer, () -> release(array));
		wrapped.put(array, cleanup);
		try {
			final ArrayImg<T, ?> image = NDArrays.asArrayImg(new BufferedArray(array, buffer), type);
			return datasets.create(new ImgPlus<>(image, name,
				new AxisType[] { Axes.X, Axes.Y }));
		}
		finally {
			Reference.reachabilityFence(buffer);
		}
	}

	/** Transfer output lifetime to the pixel storage; closing this scope is safe. */
	void retain() {
		if (closed) throw new IllegalStateException("Output scope is closed");
		retained = true;
	}

	@Override
	public void close() {
		if (closed) return;
		closed = true;
		final Set<NDArray> arrays = Collections.newSetFromMap(new IdentityHashMap<>());
		for (final Object value : outputs.values()) {
			if (value instanceof NDArray) arrays.add((NDArray) value);
		}
		arrays.addAll(wrapped.keySet());
		RuntimeException failure = null;
		for (final NDArray array : arrays) {
			try {
				final Cleaner.Cleanable cleanup = wrapped.get(array);
				if (cleanup == null) release(array);
				else if (!retained) cleanup.clean();
			}
			catch (final RuntimeException e) {
				if (failure == null) failure = e;
				else failure.addSuppressed(e);
			}
		}
		wrapped.clear();
		if (failure != null) throw failure;
	}

	private static void release(final NDArray array) {
		array.shm().unlinkOnClose(true);
		array.close();
	}

	/** Feed the tracked buffer to ImgLib2-Appose without allocating or copying. */
	private static final class BufferedArray extends NDArray {
		private final ByteBuffer buffer;

		BufferedArray(final NDArray array, final ByteBuffer buffer) {
			super(array.dType(), array.shape(), array.shm());
			this.buffer = buffer;
		}

		@Override
		public ByteBuffer buffer() {
			return buffer;
		}
	}
}
