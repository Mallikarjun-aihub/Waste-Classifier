package com.wasteclassifier;

import ai.djl.Model;
import ai.djl.inference.Predictor;
import ai.djl.modality.Classifications;
import ai.djl.modality.cv.Image;
import ai.djl.modality.cv.ImageFactory;
import ai.djl.modality.cv.util.NDImageUtils;
import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.nn.Blocks;
import ai.djl.nn.SequentialBlock;
import ai.djl.nn.core.Linear;
import ai.djl.repository.zoo.Criteria;
import ai.djl.repository.zoo.ZooModel;
import ai.djl.translate.Batchifier;
import ai.djl.translate.Translator;
import ai.djl.translate.TranslatorContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class WasteClassifier implements AutoCloseable {

    private final ZooModel<NDList, NDList> backboneModel;
    private final Model model;
    private final Predictor<Image, Classifications> predictor;

    public WasteClassifier(Path modelDir) throws Exception {
        List<String> classes = Files.readAllLines(modelDir.resolve("synset.txt"));

        // 1. Pretrained ResNet-18 backbone (only used as the starting structure)
        Criteria<NDList, NDList> criteria = Criteria.builder()
                .setTypes(NDList.class, NDList.class)
                .optModelUrls("djl://ai.djl.pytorch/resnet18_embedding")
                .optEngine("PyTorch")
                .optOption("trainParam", "true")
                .build();
        backboneModel = criteria.loadModel();

        // 2. Same structure as training: backbone + flatten + 6-class layer
        SequentialBlock block = new SequentialBlock();
        block.add(backboneModel.getBlock());
        block.add(Blocks.batchFlattenBlock());
        block.add(Linear.builder().setUnits(classes.size()).build());

        // 3. Fresh model that gets our trained weights
        model = Model.newInstance("waste-classifier", "PyTorch");
        model.setBlock(block);
        model.load(modelDir, "waste-classifier");

        predictor = model.newPredictor(new WasteTranslator(classes));
    }

    public Classifications classify(Path imagePath) throws Exception {
        Image img = ImageFactory.getInstance().fromFile(imagePath);
        return predictor.predict(img);
    }

    @Override
    public void close() {
        predictor.close();
        model.close();
        backboneModel.close();
    }

    // Prepares an image the same way we did during training
    private static class WasteTranslator implements Translator<Image, Classifications> {
        private final List<String> classes;

        WasteTranslator(List<String> classes) {
            this.classes = classes;
        }

        @Override
        public NDList processInput(TranslatorContext ctx, Image input) {
            NDArray array = input.toNDArray(ctx.getNDManager(), Image.Flag.COLOR);
            array = NDImageUtils.resize(array, 224, 224);
            array = NDImageUtils.toTensor(array);
            array = NDImageUtils.normalize(array,
                    new float[] { 0.485f, 0.456f, 0.406f },
                    new float[] { 0.229f, 0.224f, 0.225f });
            return new NDList(array);
        }

        @Override
        public Classifications processOutput(TranslatorContext ctx, NDList list) {
            NDArray probabilities = list.singletonOrThrow().softmax(0);
            return new Classifications(classes, probabilities);
        }

        @Override
        public Batchifier getBatchifier() {
            return Batchifier.STACK;
        }
    }
}