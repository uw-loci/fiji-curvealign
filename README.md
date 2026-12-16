# Fiji CurveAlign

Fiji plugin integrating tme-quant workflows, with a Java front end and a Python backend powered by [Appose](https://docs.apposed.org/).

## Python backend setup

The first version uses an existing tme-quant `uv` environment. Install CurveLab
locally according to the [tme-quant installation instructions](https://github.com/uw-loci/tme-quant/blob/main/doc/INSTALL.md),
then run `bash bin/install.sh` from the tme-quant checkout. The installer builds
the proprietary curvelet backend locally and includes the Python Appose worker.
CurveLab itself is not distributed with this plugin.

In Fiji, run **Plugins > CurveAlign > Curvelets**, choose a 2D scalar input image, and
select the tme-quant checkout's `.venv` directory as the Python environment.
The dialog's **Outputs to show** section has an Images column and a Tables column. Checked results open in two windows,
**CurveAlign images** and **CurveAlign tables**, with one tab per result. Both windows support zooming across all tabs
via `Cmd`/`Ctrl` + `+`/`-`/`0`, `Cmd`/`Ctrl` + scroll wheel, mouse side-scroll wheel (toggleable via **Side-scroll zooms**),
trackpad pinch-to-zoom, and the zoom toolbar buttons (plus click-and-drag panning, **Fit**, and image rotation across all
image tabs via two-finger trackpad twist on macOS, the toolbar rotate/Spin buttons, Alt+drag or right-drag on the canvas,
Alt+scroll wheel, and `Cmd`/`Ctrl` + `[`/`]`/`R` or `Alt` + Left/Right). Unchecked
results are not shown. When a boundary mask is used, the boundary summary can be
included. FIRE modes additionally require a CT-FIRE results directory; boundary
analysis accepts a matching 2D mask.

Analysis stays in memory unless **Save analysis files to disk** is checked. Checking
it requires an output directory and writes the TIFF, CSV, and Excel files there.

The image is copied to Appose shared memory as a 32-bit floating-point array.

## TODO

- Test UDCT python library backend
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
