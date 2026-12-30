import sys

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

import matplotlib

matplotlib.use("Agg")

import numpy as np
import pandas as pd
from appose import NDArray
from pycurvelets.models import (
    AdvancedAnalysisOptions,
    BoundaryParameters,
    FiberAnalysisParameters,
    ImageInputParameters,
    OutputControlParameters,
)
from pycurvelets.process_image import process_image, process_image_to_files

image = np.asarray(img.ndarray()).T
if image.ndim != 2:
    raise ValueError(f"Expected a 2D input image, got shape {image.shape}.")
mask = None if boundary_mask is None else np.asarray(boundary_mask.ndarray()).T
save_to_disk = bool(save_files)
output_params = OutputControlParameters(
    output_directory=None if output_dir is None else str(output_dir),
    make_associations=True,
    make_map=True,
    make_overlay=True,
    make_feature_file=True,
)
analysis_kwargs = dict(
    image_params=ImageInputParameters(img=image, img_name=img_name),
    fiber_params=FiberAnalysisParameters(
        fiber_mode=fiber_mode,
        keep=keep,
        fire_directory=fire_dir,
    ),
    output_params=output_params,
    boundary_params=BoundaryParameters(
        distance_threshold=distance_threshold,
        tif_boundary=3 if mask is not None else 0,
        boundary_img=mask,
    ),
    advanced_options=AdvancedAnalysisOptions(
        exclude_fibers_in_mask=mask is not None,
        heatmap_STD_filter_size=16,
    ),
)
result = (
    process_image_to_files(**analysis_kwargs)
    if save_to_disk
    else process_image(**analysis_kwargs)
)

features = None if result is None else result.get("fib_feat_df")
if features is None:
    raise RuntimeError("No fibers detected.")


def to_appose_array(image):
    image = np.asarray(image)
    if image.ndim == 3 and image.shape[-1] >= 3:
        rgb = image[..., :3].astype(np.uint32)
        image = (
            (np.uint32(255) << 24)
            | (rgb[..., 0] << 16)
            | (rgb[..., 1] << 8)
            | rgb[..., 2]
        )
    else:
        image = image.astype(np.float32, copy=False)
    shared = NDArray(image.dtype.name, list(image.shape))
    np.copyto(shared.ndarray(), image)
    return shared


def _json_number(value):
    if value is None or pd.isna(value):
        return None
    number = float(value)
    if not np.isfinite(number):
        return None
    return number


def dataframe_to_appose_table(frame):
    """Columnar JSON that Appose can decode. Missing numbers become null."""
    columns = [str(name) for name in frame.columns]
    types = [
        "double" if pd.api.types.is_numeric_dtype(frame[name]) else "string"
        for name in frame.columns
    ]
    data = []
    for row in frame.itertuples(index=False, name=None):
        encoded = []
        for value, kind in zip(row, types):
            if kind == "double":
                encoded.append(_json_number(value))
            elif value is None or pd.isna(value):
                encoded.append(None)
            else:
                encoded.append(str(value))
        data.append(encoded)
    return {"columns": columns, "types": types, "data": data}


for name, image in result["images"].items():
    task.outputs[name] = to_appose_array(image)

table_outputs = {
    "fiber_features": "fiber_features",
    "histogram": "angle_histogram",
    "heatmap_values": "heatmap_values",
    "boundary_summary": "boundary_summary",
}
for source_name, output_name in table_outputs.items():
    frame = result.get("tables", {}).get(source_name)
    if frame is not None:
        task.outputs[output_name] = dataframe_to_appose_table(frame)

angles = features["fiber_absolute_angle"]
summary = (
    f"Fibers: {len(features)}; angle mean: {angles.mean():.2f}; "
    f"std: {angles.std():.2f} degrees"
)
if "alignment_mean" in features:
    summary += f"; alignment mean: {features['alignment_mean'].mean():.4f}"

task.outputs["summary"] = summary
