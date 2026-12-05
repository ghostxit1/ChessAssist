# Maia Models Directory

Place your converted Maia 3 TensorFlow Lite models here:

- `maia_1100.tflite` - Maia 1100 Elo
- `maia_1500.tflite` - Maia 1500 Elo  
- `maia_1900.tflite` - Maia 1900 Elo

## Model Requirements

- **Input shape**: `[1, 64, 96]` (batch, squares, feature planes)
- **Output 1 (Policy)**: `[1, 4672]` - move logits for all possible UCI moves
- **Output 2 (Value)**: `[1, 3]` - win/draw/loss logits

## Conversion from Maia PyTorch

```python
import torch
import tensorflow as tf

# Load PyTorch model
model = torch.load('maia_1500.pt', map_location='cpu')
model.eval()

# Convert to TensorFlow/Keras then TFLite
# (Requires matching architecture - see Maia Chess repo for details)

converter = tf.lite.TFLiteConverter.from_keras_model(tf_model)
converter.optimizations = [tf.lite.Optimize.DEFAULT]
converter.target_spec.supported_ops = [
    tf.lite.OpsSet.TFLITE_BUILTINS,
    tf.lite.OpsSet.SELECT_TF_OPS
]
tflite_model = converter.convert()

with open('maia_1500.tflite', 'wb') as f:
    f.write(tflite_model)
```

## Download Pre-converted Models

If available from the Maia Chess project, download and place here.

**Note**: These files are gitignored due to size. Add them locally before building.