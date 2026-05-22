/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.mycompany.email_alert_system;

import jakarta.mail.Session;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollBar;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.ScheduledExecutorService;
import javax.swing.JScrollPane;


/**
 * UI version of the Email Alert System.
 * 
 * This class creates a Swing window where the user can:
 * 1. Enter SMTP/email settings.
 * 2. Save those settings to config.properties.
 * 3. Send one test email.
 * 4. Start or stop repeated scheduled emails.
 */
public class EmailAlertUI extends JFrame{
    //The UI reads from and wrtes to the same cofig file used by he console app.
    private static final String CONFIG_FILE = "config.properties";
    
    //Used to add timestamps to message in the status area.
    private static final DateTimeFormatter TS_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    
    //Form fields are kept as instance variable so button handlers can read and update them.
    //JTextField is used for normal text. 
    //JPasswordField hides password characters.
    //JSpinner is used for numbers so users cannot easily type invalid text.
    private final JTextField smtpHost = new JTextField(24);
    private final JSpinner smtpPort = new JSpinner(new SpinnerNumberModel(587, 1, 65535, 1));
    private final JTextField smtpUser = new JTextField(24);
    private final JPasswordField smtpPassword = new JPasswordField(24);
    private final JTextField smtpFrom = new JTextField(24);
    private final JTextField smtpTo = new JTextField(24);
    private final JCheckBox smtpStartTls = new JCheckBox("StartTLS", true);
    private final JCheckBox smtpSsl= new JCheckBox("SSL", false);
    private final JTextField mailSubject = new JTextField(32);
    private final JTextArea mailBody = new JTextArea(6, 32);
    private final JSpinner intervalMinutes = new JSpinner(new SpinnerNumberModel(60, 1, 10080, 1));
    private final JSpinner initialDelaySeconds = new JSpinner(new SpinnerNumberModel(5, 0, 3600, 1));
    private final JTextArea statusArea = new JTextArea(6, 32);
    
    //This is null when the scheduler is stopped.
    //While when the scheduler is running, it stores the active ScheduledExecutorService.
    private ScheduledExecutorService scheduler;
    
    /**
     * Programs starting point for the UI app.
     */
    public static void main(String[] args){
        //Swing UI changes should run on the Event dispatch thread.
        //The Event Dispatch Thread is the special Swing thread that handles clicks,
        //typings, repainting, and other UI events.
        SwingUtilities.invokeLater(() ->{
            try{
                //use the OS's native-looking style when available.
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            }catch(Exception ignored){
                //If the system look and feel is unavailable, swing will use its default theme.
            }
            EmailAlertUI ui = new EmailAlertUI();
            ui.setVisible(true);
        });
    }
    
    /**
     * A constructor runs when new EmailAlertUI() is called.
     */
    public EmailAlertUI(){
        super("Email Alert Scheduler");
        
        // Basic window setup.
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(720, 680));
        setLocationRelativeTo(null);
        
        //GridBagLayout lets each row have a label on the left and a field on the right.
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        
        // row keeps track of which form line we are addings.
        int row = 0;
        addRow(form, row++, "SMTP Host", smtpHost);
        addRow(form, row++, "SMTP Port", smtpPort);
        addRow(form, row++, "SMTP Username", smtpUser);
        addRow(form, row++, "SMTP Password", smtpPassword);
        addRow(form, row++, "From Address", smtpFrom);
        addRow(form, row++, "To Addresses", smtpTo);
        addRow(form, row++, "Security", wrapPanel(smtpStartTls, smtpSsl));
        addRow(form, row++, "Subject", mailSubject);
        addRow(form, row++, "Body", new JScrollPane(mailBody));
        addRow(form, row++, "Interval (minutes)", intervalMinutes);
        addRow(form, row++, "Initial Delay (sec)", initialDelaySeconds);
        
        //Action buttons are placed in a separate panel at the top of the window
        JPanel actions = new JPanel();
        JButton loadBtn = new JButton("Load");
        JButton saveBtn = new JButton("Save");
        JButton testBtn = new JButton("Send Test");
        JButton startBtn = new JButton("Start");
        JButton stopBtn = new JButton("Stop");
        
        //Stop should be disabled at first because no scheduler is running yet.
        stopBtn.setEnabled(false);
        actions.add(loadBtn);
        actions.add(saveBtn);
        actions.add(testBtn);
        actions.add(startBtn);
        actions.add(stopBtn);
        
        //The status area shows message such as "Config loaded" or "Test email failed".
        statusArea.setEditable(false);
        statusArea.setLineWrap(true);
        statusArea.setWrapStyleWord(true);
        
        // Put the status area in a scroll pane so old message stay visible
        JScrollPane statusPane = new JScrollPane(statusArea);
        statusPane.setBorder(BorderFactory.createTitledBorder("Status"));
        
        add(form, BorderLayout.CENTER);
        add(actions, BorderLayout.NORTH);
        add(statusPane, BorderLayout.SOUTH);
        
        //Each button is connected to the method that performs its actions.
        loadBtn.addActionListener(e -> loadConfigToForm());
        saveBtn.addActionListener(e -> saveConfigFromForm());
        testBtn.addActionListener(e -> sendTestEmail());
        startBtn.addActionListener(e -> startScheduler(startBtn, stopBtn));
        stopBtn.addActionListener(e -> stopScheduler(startBtn, stopBtn));
        
        // Load saved values immediately so the form is filled when the windowo opens.
        loadConfigToForm();
    }
    
    private void addRow(JPanel panel, int row, String label, java.awt.Component field){
        // Left side: label text.
        GridBagConstraints left = new GridBagConstraints(); 
        
        //gridx is the column number,
        //gridy is the row number
        //Column 0 is for labels.
        left.gridx = 0;
        left.gridy = row;
        
        //WEST means  the label is aligned to the left side of its cell.
        left.anchor = GridBagConstraints.WEST;
        
        //Insets add spacing around the component: top, left, bottom, right.
        left.insets = new Insets(4, 0, 4, 8);
        panel.add(new JLabel(label), left);
        
        //Right side: input field. It grows horizontally when the window is resized.
        GridBagConstraints right = new GridBagConstraints();
        
        //Column 1 fis for the input component.
        right.gridx = 1;
        right.gridy = row;
        
        //weightx tells GridBagLayout this colun should recieve extra horizontal space.
        right.weightx = 1;
        
        //HORIZONTAL means the field stretches left-to-right, but not vertically.
        right.fill = GridBagConstraints.HORIZONTAL;
        right.insets = new Insets(4, 0, 4, 0);
        panel.add(field, right);
    }
    
    /**
     * Places serval UI controls into one small panel
     * This  is used for StartTls and SSL checkboxes so that they can share one form row.
     */
    private JPanel wrapPanel(java.awt.Component... components){
        //Useful when a single row needs to show multiple controls , such as checkboxes.
        JPanel panel = new JPanel();
        for(java.awt.Component c : components){
            panel.add(c);
        }
        return panel;
    }
    
    
    /**
     * Reads config.properties and copies the values into the form fields.
     */
    private void loadConfigToForm(){
        Properties props = new Properties();
        
        //If the file exists, read it. Otherwise the default values below will be used.
        if(Files.exists(Path.of(CONFIG_FILE))){
            try(InputStream in = Files.newInputStream(Path.of(CONFIG_FILE))){
                props.load(in);
            }catch(IOException e){
                appendStatus("Failed to load config: " + e.getMessage());                
            }
        }
        
        //Fill each UI control from the properties file, with a safe default if missing.
        // getProperty(key, defaultValue) returns defaultValue when the key is not found.
        smtpHost.setText(props.getProperty("smtp.host", ""));
        smtpPort.setValue(parseInt(props.getProperty("smtp.port"), 587));
        smtpUser.setText(props.getProperty("smtp.username", ""));
        smtpPassword.setText(props.getProperty("smtp.password", ""));
        smtpFrom.setText(props.getProperty("smtp.from", ""));
        smtpTo.setText(props.getProperty("smtp.to", ""));
        smtpStartTls.setSelected(parseBool(props.getProperty("smtp.starttls"), true));
        smtpSsl.setSelected(parseBool(props.getProperty("smtp.ssl"), false));
        mailSubject.setText(props.getProperty("mail.subject", "Alert: Scheduled Check (${now})"));
        
        //The config file stores line breaks as the two charactes "\n".
        //The text area should display real line breaks, so convert them here.
        mailBody.setText(props.getProperty("mail.body", "This is your scheduled alert.\\nTimestamp: ${now}").replace("\\n", "\n"));
        intervalMinutes.setValue(parseInt(props.getProperty("interval.minutes"), 60));
        initialDelaySeconds.setValue(parseInt(props.getProperty("initial.delay.seconds"), 5));
        
        appendStatus("Config loaded....");
    }
    
    /**
     * Reads the current form values and saves them into config.properties.
     * 
     */
    private void saveConfigFromForm(){
        Properties props = buildPropertiesFromForm();
        
        //Store the latest form values back into config.properties
        try(OutputStream out = Files.newOutputStream(Path.of(CONFIG_FILE))){
            props.store(out, "Email alert configuration");
            appendStatus("Config saved....");
        }catch(IOException e){
            appendStatus("Failed to save config: " + e.getMessage());
        }
    }
    
    /**
     * Sends one email immediately using the values currently shown in the form.
     * This is useful for checking the SMTP settings before starting the scheduler.
     */
    private void sendTestEmail(){
        Properties props = buildPropertiesFromForm();
        try{
            //Reuse the console app's email logic so the UI and console behave the same way.
            EmailAlertSystem.validateConfig(props);
            Session session = EmailAlertSystem.buildSession(props);
            EmailAlertSystem.sendEmail(session, props);
            appendStatus("Test email sent.");
        }catch(Exception e){
            appendStatus("Test email failed: " + e.getMessage());
            showError(e.getMessage());
        }
    }
    
    /**
     * 
     * Starts scheduled email sending.
     * The Start and Stop buttons are passed in so this method can update their enabled states.
     */
    
    private void startScheduler(JButton startBtn, JButton stopBtn){
        if(scheduler != null){
            //Prevent starting two schedulers at the same time.
            appendStatus("Scheduler already running.");
            return;
        }
        
        Properties props = buildPropertiesFromForm();
        try{
            EmailAlertSystem.validateConfig(props);
            Session session = EmailAlertSystem.buildSession(props);
            
            //Spinner stores values as Objects, so toInt safely converts them int int.
            int interval = toInt(intervalMinutes.getValue(), 60);
            int delay = toInt(initialDelaySeconds.getValue(), 5);
            
            //Reuse the scheduler logic from EmailAlertSystem instead of duplicating it here.
            scheduler = EmailAlertSystem.startScheduler(session, props, interval, delay);
            
            //Disable start with running, and enable stop so the user can end the scheduler.
            startBtn.setEnabled(false);
            stopBtn.setEnabled(true);
            appendStatus("Scheduler started. Next send will be at every " + interval + " minutes.");
        }catch(Exception e){
            appendStatus("Failed to start scheduler: " + e.getMessage());
            showError(e.getMessage());
        }
    }
    
    /**
     * Stops scheduled email sending if it is currently running.
     */
    private void stopScheduler(JButton startBtn, JButton stopBtn){
        if(scheduler != null){
            //Stop future scheduled emails and clear the scheduler references.
            scheduler.shutdownNow();;
            scheduler = null;
            startBtn.setEnabled(true);
            stopBtn.setEnabled(false);
            appendStatus("Scheduler stopped.....");
        }
    }
    
    /**
     * Converts all form fields into Properties.
     * 
     * The returned Properties object can be saved to config.properties
     * or passed directly to EmailAlertSystem for sending email.
     */
    private Properties buildPropertiesFromForm(){
        Properties props = new Properties();
        
        //Convert the values currently visible in the form into config key/value pairs
        // trim() removes extra spaces at the start/end of  text fields
        props.setProperty("smtp.host", smtpHost.getText().trim());
        props.setProperty("smtp.port", Objects.toString(smtpPort.getValue(), "587"));
        props.setProperty("smtp.username", smtpUser.getText().trim());
        
        //JPasswordField stores the password as char[] for security, so convert it to String
        //because Properties stores only String values.
        props.setProperty("smtp.password", new String(smtpPassword.getPassword()));
        props.setProperty("smtp.from", smtpFrom.getText().trim());
        props.setProperty("smtp.to", smtpTo.getText().trim());
        props.setProperty("smtp.starttls", Boolean.toString(smtpStartTls.isSelected()));
        props.setProperty("smtp.ssl", Boolean.toString(smtpSsl.isSelected()));
        props.setProperty("mail.subject", mailSubject.getText().trim());
        
        //Properties files keep new lines more reliable when saved as the text "\n".
        props.setProperty("mail.body", mailBody.getText().replace("\n", "\\n"));
        props.setProperty("interval.minutes", Objects.toString(intervalMinutes.getValue(), "60"));
        props.setProperty("initial.delay.seconds", Objects.toString(initialDelaySeconds.getValue(), "5"));
        return props;
    }
    
    /**
     * Adds a timestamped message to the status text area.
     */
    private void appendStatus(String message){
        String ts = LocalDateTime.now().format(TS_FORMAT);
        statusArea.append("[" + ts + "] " + message + "\n");
        
        //Move the cursor to the end so the newest status message is visible..
        statusArea.setCaretPosition(statusArea.getDocument().getLength());
    }
    
    /**
     * Shows an error popup dialog.
     */
    private void showError(String message){
        JOptionPane.showMessageDialog(this, message, "Error", JOptionPane.ERROR_MESSAGE);
    }
    
    /**
     * Safely converts text into an integer.
     * If the text is missing or invalid , this method return fallback instead of crashing.
     */
    private int parseInt(String value, int fallback){
        if(value == null || value.trim().isEmpty())
            return fallback;
        
        try{
            return Integer.parseInt(value.trim());
        }catch(NumberFormatException e){
            //Bad number should not crash the UI, use the provided default instead
            return fallback;
        }
    }
    
    /**
     * Safely converts text into a boolean value
     */
    private boolean parseBool(String value, boolean fallback){
        if(value == null || value.trim().isEmpty()){
            return fallback;
        }
        return Boolean.parseBoolean(value.trim());
    }
    
    /**
     * Converts a spinner value into an int.
     * This method is small but it keeps the scheduler code easier to read
     */
    private int toInt(Object value, int fallback){
        if(value instanceof Integer){
            return (Integer) value;
        }
        
        return fallback;
    }
}
