# Fiji CurveAlign

Fiji plugin integrating tme-quant workflows, with a Java front end and a Python backend powered by [Appose](https://docs.apposed.org/).

## Python backend setup

The first version uses an existing tme-quant `uv` environment. Install CurveLab
locally according to the [tme-quant installation instructions](https://github.com/uw-loci/tme-quant/blob/main/doc/INSTALL.md),
then run `bash bin/install.sh` from the tme-quant checkout. The installer builds
the proprietary curvelet backend locally and includes the Python Appose worker.
CurveLab itself is not distributed with this plugin.

In Fiji, run **Plugins > CurveAlign > Run**, choose a 2D scalar input image, and
select the tme-quant checkout's `.venv` directory as the Python environment.
The command returns and displays the generated overlay as an ImageJ2 `Dataset`.
FIRE modes additionally require a CT-FIRE results directory; boundary analysis
accepts a matching 2D mask.

The image is copied to Appose shared memory as a 32-bit floating-point array.
The generated overlay and feature files are written to the selected output
directory by the current Python API.

## TODO

- Test UDCT python library backend
- Update python API to make file output optional
- Provision and manage the tme-quant Python environment through Appose instead
	of requiring users to select an existing `.venv`.
- Improve CurveLab setup while respecting its license and the requirement that
	users obtain and build the proprietary dependency locally.
- Get something working on Windows!
- Create Update Site for fiji plugin

## Development

The Java project targets Java 21 and uses Maven. Build and run its tests with:

```shell
mvn verify
```

The Maven project includes the SciJava, ImageJ, Appose, and ImgLib2-Appose APIs.

## Output image memory

Overlay, heatmap, and reconstruction datasets now wrap the Appose shared-memory
pixels directly, using ImgLib2-Appose. Packed `uint32` color pixels are interpreted
as ARGB and exposed through ImageJ2 RGB channel views; float32 reconstruction
pixels use the same shared buffer. Neither path creates a Java pixel-array copy.
The Python adapter still copies its NumPy results into shared memory.

The Java mapping remains valid after the Python worker closes. Its lifetime is
attached to the backing direct buffer, so datasets, derived views, cursors, and
NIO buffer views can retain the pixels independently of the original command or
window. A Java Cleaner closes/unlinks the mapping after the last storage
reference is garbage-collected. Closing a window alone does not force cleanup
while another consumer still holds the data; reclamation timing depends on GC.
Received outputs that are unused, or rejected before publication, are released
when the output scope closes. Do not explicitly close the underlying Appose
array while a retained image/view is still in use.

`mvn verify` checks shared pixel access, RGB channels, non-square array layout,
retained-view lifetime, and cleanup. These tests allocate native shared memory.
To also test Python-created outputs after the worker closes, use an environment
containing Appose and NumPy (CurveLab and tme-quant are not needed for this test):

```shell
mvn verify -Dcurvealign.pythonEnvironment=/absolute/path/to/.venv
```
