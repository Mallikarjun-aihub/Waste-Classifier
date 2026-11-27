# Deep Learning Based Waste Classification System for Smart Recycling

A Java desktop app that classifies a waste image into 6 classes
(cardboard, glass, metal, paper, plastic, trash) and suggests the right bin.

## Tech
Java 17, Maven, DJL (Deep Library for Java) with PyTorch, Swing GUI.
Model: pretrained ResNet-18, fine-tuned on the TrashNet dataset (2,527 images).

## Run
1. Install JDK 17 and Maven.
2. Double-click `run.bat`, or run:
   mvn compile exec:java -Dexec.mainClass=com.wasteclassifier.WasteApp
3. Click "Upload Image" and pick a photo.

## Project structure
- WasteApp.java: Swing GUI
- WasteClassifier.java: loads the trained model and predicts
- Train.java: fine-tunes the model on the dataset
- DatasetCheck.java, ModelCheck.java, Predict.java: test helpers
- models/: trained model and class names
- dataset/: TrashNet images (training only)

## Retrain (optional, about 13 min on CPU)
mvn compile exec:java -Dexec.mainClass=com.wasteclassifier.Train

## Results
- Validation accuracy: 86% (20% held-out split of TrashNet)
- Real-photo spot check: 8/10 correct (80%)

## Limitations
- Only 6 classes; anything else is forced into one of them.
- "Trash" is the weakest class (smallest in the dataset).
- Confident mistakes are possible; the app only warns below 60% confidence.