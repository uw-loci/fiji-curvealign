package sc.fiji.curvealign;

import static org.junit.Assert.assertEquals;

import java.awt.image.BufferedImage;

import net.imagej.Dataset;
import net.imagej.DatasetService;
import net.imagej.ImgPlus;
import net.imagej.axis.Axes;
import net.imagej.axis.AxisType;
import net.imglib2.RandomAccess;
import net.imglib2.img.Img;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.type.numeric.ARGBType;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.type.numeric.real.FloatType;

import org.junit.Test;
import org.scijava.Context;

public class ResultWindowsTest {

	@Test
	public void rgbDatasetCreatedFromArgbRendersExpectedColors() {
		try (Context context = new Context(DatasetService.class)) {
			final DatasetService datasetService = context.service(DatasetService.class);
			final Img<ARGBType> img = ArrayImgs.argbs(3, 2);
			final RandomAccess<ARGBType> access = img.randomAccess();
			access.setPosition(new long[] { 0, 0 });
			access.get().set(ARGBType.rgba(255, 10, 20, 255));
			access.setPosition(new long[] { 2, 1 });
			access.get().set(ARGBType.rgba(30, 140, 250, 255));

			final Dataset dataset = datasetService.create(
				new ImgPlus<>(img, "Overlay", new AxisType[] { Axes.X, Axes.Y }));
			final BufferedImage rendered = ResultWindows.toBufferedImage(dataset);

			assertEquals(3, rendered.getWidth());
			assertEquals(2, rendered.getHeight());
			assertEquals(0xffff0a14, rendered.getRGB(0, 0));
			assertEquals(0xff1e8cfa, rendered.getRGB(2, 1));
		}
	}

	@Test
	public void floatDatasetScalesLinearlyAndMapsNaNToBlack() {
		try (Context context = new Context(DatasetService.class)) {
			final DatasetService datasetService = context.service(DatasetService.class);
			final Img<FloatType> img = ArrayImgs.floats(3, 1);
			final RandomAccess<FloatType> access = img.randomAccess();
			access.setPosition(new long[] { 0, 0 });
			access.get().set(-10.0f);
			access.setPosition(new long[] { 1, 0 });
			access.get().set(10.0f);
			access.setPosition(new long[] { 2, 0 });
			access.get().set(Float.NaN);

			final Dataset dataset = datasetService.create(
				new ImgPlus<>(img, "Reconstruction", new AxisType[] { Axes.X, Axes.Y }));
			final BufferedImage rendered = ResultWindows.toBufferedImage(dataset);

			assertEquals(0xff000000, rendered.getRGB(0, 0));
			assertEquals(0xffffffff, rendered.getRGB(1, 0));
			assertEquals(0xff000000, rendered.getRGB(2, 0));
		}
	}

	@Test
	public void unsignedByte2DDatasetPreservesGrayscaleValues() {
		try (Context context = new Context(DatasetService.class)) {
			final DatasetService datasetService = context.service(DatasetService.class);
			final Img<UnsignedByteType> img = ArrayImgs.unsignedBytes(2, 1);
			final RandomAccess<UnsignedByteType> access = img.randomAccess();
			access.setPosition(new long[] { 0, 0 });
			access.get().set(42);
			access.setPosition(new long[] { 1, 0 });
			access.get().set(200);

			final Dataset dataset = datasetService.create(
				new ImgPlus<>(img, "Gray", new AxisType[] { Axes.X, Axes.Y }));
			final BufferedImage rendered = ResultWindows.toBufferedImage(dataset);

			assertEquals(0xff2a2a2a, rendered.getRGB(0, 0));
			assertEquals(0xffc8c8c8, rendered.getRGB(1, 0));
		}
	}
}
