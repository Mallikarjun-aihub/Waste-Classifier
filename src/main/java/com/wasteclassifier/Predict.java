package com.wasteclassifier;

import ai.djl.modality.Classifications;
import java.nio.file.Paths;

public class Predict {
    public static void main(String[] args) throws Exception {
        String image = args.length > 0 ? args[0] : "test.jpg";

        try (WasteClassifier classifier = new WasteClassifier(Paths.get("models"))) {
            Classifications result = classifier.classify(Paths.get(image));
            Classifications.Classification best = result.best();
            System.out.println("Prediction: " + best.getClassName()
                    + " (" + String.format("%.1f", best.getProbability() * 100) + "%)");
            System.out.println("Top 3: " + result.topK(3));
        }
    }
}