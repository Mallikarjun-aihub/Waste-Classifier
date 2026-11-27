package com.wasteclassifier;

import ai.djl.Model;
import ai.djl.ndarray.NDList;
import ai.djl.nn.Blocks;
import ai.djl.nn.Block;
import ai.djl.nn.SequentialBlock;
import ai.djl.nn.core.Linear;
import ai.djl.repository.zoo.Criteria;
import ai.djl.repository.zoo.ZooModel;
import ai.djl.training.util.ProgressBar;

public class ModelCheck {
    public static void main(String[] args) throws Exception {
        Criteria<NDList, NDList> criteria = Criteria.builder()
                .setTypes(NDList.class, NDList.class)
                .optModelUrls("djl://ai.djl.pytorch/resnet18_embedding")
                .optEngine("PyTorch")
                .optOption("trainParam", "true")
                .optProgress(new ProgressBar())
                .build();

        try (ZooModel<NDList, NDList> model = criteria.loadModel()) {
            Block backbone = model.getBlock();

            SequentialBlock newBlock = new SequentialBlock();
            newBlock.add(backbone);
            newBlock.add(Blocks.batchFlattenBlock());
            newBlock.add(Linear.builder().setUnits(6).build());
            model.setBlock(newBlock);

            System.out.println("Model ready with new block: " + model.getBlock());
        }
    }
}