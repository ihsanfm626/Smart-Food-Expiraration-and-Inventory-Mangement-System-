package id.ac.unsil.freshstock.view;

import java.awt.*;
import javax.swing.*;

/** Form dua kolom yang rapi dan mudah dibaca tanpa absolute positioning. */
public final class FormPanel extends JPanel {
    private static final long serialVersionUID = 1L;
    private int row;

    public FormPanel() {
        super(new GridBagLayout());
        setOpaque(false);
    }

    public void field(String text, JComponent input) {
        GridBagConstraints label = new GridBagConstraints();
        label.gridx = 0; label.gridy = row;
        label.anchor = GridBagConstraints.WEST;
        label.insets = new Insets(6, 0, 10, 18);
        JLabel name = new JLabel(text);
        name.setForeground(UiSupport.TEXT);
        name.setFont(name.getFont().deriveFont(Font.BOLD, 12.5f));
        name.setLabelFor(input);
        add(name, label);

        GridBagConstraints value = new GridBagConstraints();
        value.gridx = 1; value.gridy = row++;
        value.weightx = 1;
        value.anchor = GridBagConstraints.WEST;
        value.fill = input instanceof JSpinner ? GridBagConstraints.NONE : GridBagConstraints.HORIZONTAL;
        value.insets = new Insets(6, 0, 10, 0);
        add(input, value);
    }
}

