package com.wasteclassifier;

import ai.djl.modality.Classifications;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;

public class WasteApp extends JFrame {

    private WasteClassifier classifier;
    private final JLabel imageLabel = new JLabel("No image selected", SwingConstants.CENTER);
    private final JLabel resultLabel = new JLabel("Starting...", SwingConstants.CENTER);
    private final JLabel binLabel = new JLabel(" ", SwingConstants.CENTER);
    private final JButton uploadButton = new JButton("Upload Image");
    private final Map<String, String> binTips = new HashMap<String, String>();

    public WasteApp() {
        super("Smart Waste Classifier");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        binTips.put("cardboard", "Flatten it and put it in the paper/cardboard recycling bin.");
        binTips.put("glass", "Rinse it and put it in the glass recycling bin.");
        binTips.put("metal", "Rinse it and put it in the metal/dry recyclable bin.");
        binTips.put("paper", "Keep it dry and put it in the paper recycling bin.");
        binTips.put("plastic", "Rinse it and put it in the plastic recycling bin.");
        binTips.put("trash", "Not recyclable. Put it in the general waste bin.");

        imageLabel.setPreferredSize(new Dimension(440, 340));
        imageLabel.setBorder(BorderFactory.createLineBorder(Color.GRAY));
        resultLabel.setFont(new Font("SansSerif", Font.BOLD, 20));
        binLabel.setFont(new Font("SansSerif", Font.PLAIN, 14));

        uploadButton.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                chooseImage();
            }
        });

        JPanel buttonPanel = new JPanel();
        buttonPanel.add(uploadButton);

        JPanel bottom = new JPanel(new GridLayout(3, 1, 0, 6));
        bottom.add(resultLabel);
        bottom.add(binLabel);
        bottom.add(buttonPanel);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        root.add(imageLabel, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        setContentPane(root);

        pack();
        setLocationRelativeTo(null);
        loadModel();
    }

    // Load the model in the background so the window doesn't freeze
    private void loadModel() {
        resultLabel.setText("Loading model...");
        uploadButton.setEnabled(false);
        new SwingWorker<WasteClassifier, Void>() {
            @Override
            protected WasteClassifier doInBackground() throws Exception {
                return new WasteClassifier(Paths.get("models"));
            }

            @Override
            protected void done() {
                try {
                    classifier = get();
                    resultLabel.setText("Model ready. Upload an image.");
                    uploadButton.setEnabled(true);
                } catch (Exception e) {
                    resultLabel.setText("Could not load model");
                    e.printStackTrace();
                }
            }
        }.execute();
    }

    private void chooseImage() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("Images", "jpg", "jpeg", "png"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            File file = chooser.getSelectedFile();
            if (showImage(file)) {
                classify(file);
            }
        }
    }

    private boolean showImage(File file) {
        try {
            BufferedImage img = ImageIO.read(file);
            if (img == null) {
                resultLabel.setText("That file is not a valid image");
                return false;
            }
            double scale = Math.min(420.0 / img.getWidth(), 320.0 / img.getHeight());
            int w = (int) (img.getWidth() * scale);
            int h = (int) (img.getHeight() * scale);
            imageLabel.setText(null);
            imageLabel.setIcon(new ImageIcon(img.getScaledInstance(w, h, Image.SCALE_SMOOTH)));
            return true;
        } catch (Exception e) {
            resultLabel.setText("Could not open image");
            return false;
        }
    }

    private void classify(final File file) {
        resultLabel.setText("Classifying...");
        binLabel.setText(" ");
        uploadButton.setEnabled(false);
        new SwingWorker<Classifications, Void>() {
            @Override
            protected Classifications doInBackground() throws Exception {
                return classifier.classify(file.toPath());
            }

            @Override
            protected void done() {
                try {
                    Classifications.Classification best = get().best();
                    String name = best.getClassName();
                    double confidence = best.getProbability() * 100;
                    String label = Character.toUpperCase(name.charAt(0)) + name.substring(1);
                    String percent = String.format("%.1f", confidence);

                    if (confidence < 60) {
                        resultLabel.setText("Not sure. Best guess: " + label + " (" + percent + "%)");
                    } else {
                        resultLabel.setText(label + " (" + percent + "%)");
                    }
                    binLabel.setText(binTips.get(name));
                } catch (Exception e) {
                    resultLabel.setText("Classification failed");
                    e.printStackTrace();
                }
                uploadButton.setEnabled(true);
            }
        }.execute();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(new Runnable() {
            @Override
            public void run() {
                new WasteApp().setVisible(true);
            }
        });
    }
}