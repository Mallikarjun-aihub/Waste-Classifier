package com.wasteclassifier;

import ai.djl.basicdataset.cv.classification.ImageFolder;
import ai.djl.modality.cv.transform.Resize;
import ai.djl.modality.cv.transform.ToTensor;
import ai.djl.training.util.ProgressBar;
import java.nio.file.Paths;

public class DatasetCheck {
    public static void main(String[] args) throws Exception {
        ImageFolder dataset = ImageFolder.builder()
                .setRepositoryPath(Paths.get("dataset/dataset-resized"))
                .addTransform(new Resize(224, 224))
                .addTransform(new ToTensor())
                .setSampling(32, true)
                .build();

        dataset.prepare(new ProgressBar());

        System.out.println("Classes: " + dataset.getSynset());
        System.out.println("Total images: " + dataset.size());
    }
}