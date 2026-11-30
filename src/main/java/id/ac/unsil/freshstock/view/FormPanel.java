package id.ac.unsil.freshstock.view;

import java.awt.*;
import javax.swing.*;

/** Form dua kolom yang dapat membesar tanpa absolute positioning. */
public final class FormPanel extends JPanel {
    private static final long serialVersionUID = 1L;
    private int row;
    public FormPanel() { super(new GridBagLayout()); }
    public void field(String text, JComponent input) {
        GridBagConstraints label = new GridBagConstraints(); label.gridx = 0; label.gridy = row;
        label.anchor = GridBagConstraints.WEST; label.insets = new Insets(4, 0, 10, 16);
        JLabel name = new JLabel(text); name.setLabelFor(input); add(name, label);
        GridBagConstraints value = new GridBagConstraints(); value.gridx = 1; value.gridy = row++;
        value.weightx = 1; value.fill = GridBagConstraints.HORIZONTAL; value.insets = new Insets(4, 0, 10, 0);
        add(input, value);
    }
}

