package com.wasteclassifier;

import ai.djl.basicdataset.cv.classification.ImageFolder;
import ai.djl.metric.Metrics;
import ai.djl.modality.cv.transform.Normalize;
import ai.djl.modality.cv.transform.Resize;
import ai.djl.modality.cv.transform.ToTensor;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.types.Shape;
import ai.djl.nn.Blocks;
import ai.djl.nn.SequentialBlock;
import ai.djl.nn.core.Linear;
import ai.djl.repository.zoo.Criteria;
import ai.djl.repository.zoo.ZooModel;
import ai.djl.training.DefaultTrainingConfig;
import ai.djl.training.EasyTrain;
import ai.djl.training.Trainer;
import ai.djl.training.dataset.RandomAccessDataset;
import ai.djl.training.evaluator.Accuracy;
import ai.djl.training.listener.TrainingListener;
import ai.djl.training.loss.Loss;
import ai.djl.training.optimizer.Optimizer;
import ai.djl.training.tracker.Tracker;
import ai.djl.training.util.ProgressBar;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class Train {
    public static void main(String[] args) throws Exception {
        int batchSize = 32;
        int epochs = 5;

        // 1. Load data
        ImageFolder dataset = ImageFolder.builder()
                .setRepositoryPath(Paths.get("dataset/dataset-resized"))
                .addTransform(new Resize(224, 224))
                .addTransform(new ToTensor())
                .addTransform(new Normalize(
                        new float[] { 0.485f, 0.456f, 0.406f },
                        new float[] { 0.229f, 0.224f, 0.225f }))
                .setSampling(batchSize, true)
                .build();
        dataset.prepare(new ProgressBar());

        // 2. Split 80% train / 20% validation
        RandomAccessDataset[] splits = dataset.randomSplit(8, 2);
        RandomAccessDataset trainSet = splits[0];
        RandomAccessDataset validateSet = splits[1];

        // 3. Pretrained model + new 6-class layer
        Criteria<NDList, NDList> criteria = Criteria.builder()
                .setTypes(NDList.class, NDList.class)
                .optModelUrls("djl://ai.djl.pytorch/resnet18_embedding")
                .optEngine("PyTorch")
                .optOption("trainParam", "true")
                .optProgress(new ProgressBar())
                .build();

        try (ZooModel<NDList, NDList> model = criteria.loadModel()) {
            SequentialBlock newBlock = new SequentialBlock();
            newBlock.add(model.getBlock());
            newBlock.add(Blocks.batchFlattenBlock());
            newBlock.add(Linear.builder().setUnits(6).build());
            model.setBlock(newBlock);

            // 4. Training settings
            DefaultTrainingConfig config = new DefaultTrainingConfig(Loss.softmaxCrossEntropyLoss())
                    .addEvaluator(new Accuracy())
                    .optOptimizer(Optimizer.adam()
                            .optLearningRateTracker(Tracker.fixed(0.0001f))
                            .build())
                    .addTrainingListeners(TrainingListener.Defaults.logging());

            // 5. Train
            try (Trainer trainer = model.newTrainer(config)) {
                trainer.setMetrics(new Metrics());
                trainer.initialize(new Shape(batchSize, 3, 224, 224));
                EasyTrain.fit(trainer, epochs, trainSet, validateSet);
            }

            // 6. Save model and class names
            Path dir = Paths.get("models");
            Files.createDirectories(dir);
            model.save(dir, "waste-classifier");
            Files.write(dir.resolve("synset.txt"), dataset.getSynset());
            System.out.println("Saved to " + dir.toAbsolutePath());
        }
    }
}