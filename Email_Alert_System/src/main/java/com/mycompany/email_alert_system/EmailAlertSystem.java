/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.mycompany.email_alert_system;

import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage; 

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * This class does the main work of the project:
 * 1. Read email settings from config.properties.
 * 2. Create  a Jakarta Mail SMTP session.
 * 3. Send an email immediately when the scheduler runs.
 * 4. Repeat the email at the interval chosen in the config file.
 * 
 */
public class EmailAlertSystem {
    //The app reads all email and scheduler settings from this file.
    private static final String CONFIG_FILE = "config.properties";
    
    //Common timestamp format used whenreplacing the ${now} token in emails.
    private static final DateTimeFormatter TS_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    
    
    /**
     * Program starting point for the console app
     * 
     * The "throws Exception" works if something goes wrong,
     * such as missing config file or email login failure, Java will print error
     */
    
    public static void main(String[] args) throws Exception{
        //Load settings first, then make the required fields are present.
        Properties config = loadConfig();
        validateConfig(config);
        
        //The Session stores SMTP server settings and login details for Jakarta Mail
        Session session = buildSession(config);
        int intervalMinutes = getInt(config, "interval.minutes", 60);
        int initialDelaySeconds = getInt(config, "initial.delay.seconds", 5);
        
        //keep the program alive after scheduling, otherwise main() would exit.
        ScheduledExecutorService scheduler = startScheduler(session, config, intervalMinutes, initialDelaySeconds);
        scheduler.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS);
    }
    
    /**
     * reads config.properties and return  all key/value pairs as Properties object
     * 
     * key = smtp.host
     * value = smtp.gmail.com
     */
    static Properties loadConfig() throws IOException{
        Properties props = new Properties();
        
        // try-with-resources automatically closes the file after it is loaded
        //This prevents file handles from being left open by mistake
        try(InputStream in = Files.newInputStream(Path.of(CONFIG_FILE))){
            props.load(in);
        }
        return props;
    }
    
    /**
     * Makes sure all required configuration values exist before trying to send the mail.
     * 
     */
    static void validateConfig(Properties config){
        //check oly the values that the app cannot work without
        require(config, "smtp.host");
        require(config, "smtp.port");
        require(config, "smtp.username");
        require(config, "smtp.password");
        require(config, "smtp.from");
        require(config, "smtp.to");
        require(config, "mail.subject");
        require(config, "mail.body");
    }
    
    /**
     * Builds the Jakarta Mail Session.
     * 
     * It is like a connection settings Jakarta Mail needs before it can talk to SMTP sever
     */
    static Session buildSession(Properties config){
        // mailProps contains te standard Jakarta Mail keys used for SMTP.
        Properties mailProps = new Properties();
        mailProps.put("mail.smtp.auth", "true");
        mailProps.put("mail.smtp.host", config.getProperty("smtp.host"));
        mailProps.put("mail.smtp.port", config.getProperty("smtp.port"));
        
        //StartTLS usually uses port 587. SSL usually uses prot 465.
        //Gmail commoly works with StartTLS = true & SSL = false
        boolean startTls = getBool(config, "smtp.starttls", true);
        boolean sslEnable = getBool(config, "smtp.ssl", false);
        mailProps.put("mail.smtp.starttls.enable", Boolean.toString(startTls));
        mailProps.put("mail.smtp.ssl.enable", Boolean.toString(sslEnable));
        
        String username = config.getProperty("smtp.username");
        String password = config.getProperty("smtp.password");
        
        // The Authenticator gives Jakarta Mail the username and password when it connects.
        //This anonymous inner class overrides getPasswordAuthentication() to supply login data.
        return Session.getInstance(mailProps, new Authenticator(){
            @Override
            protected PasswordAuthentication getPasswordAuthentication(){
                return new PasswordAuthentication(username, password);
            }
        });
    }
    
    /**
     * Creates and sends one email using the supplied mail Session and config values
     * 
     */
    static void sendEmail(Session session, Properties config) throws Exception{
        //MimeMessage represents one emal message, including sender, receiver, subject and body
        MimeMessage message = new MimeMessage(session);
        
        //Sender email address
        message.setFrom(new InternetAddress(config.getProperty("smtp.from")));
        
        //Receiver addresses. Message.RecipientType.TO means normal visible recipients.
        message.setRecipients(Message.RecipientType.TO, parseRecipients(config.getProperty("smtp.to")));
        
        String now = LocalDateTime.now().format(TS_FORMAT);
        
        //Replace ${now} in the subject/body with the current timestamp
        String subject = applyTokens(config.getProperty("mail.subject"), now);
        String body = applyTokens(config.getProperty("mail.body"), now);
        
        //Properties files store line breaks as "\n", so convert them before sending.
        body = body.replace("\\n", "\n");
        
        message.setSubject(subject, "UTF-8");
        message.setText(body, "UTF-8");
        
        //This line actually connects to the SMTP server and sends the email
        Transport.send(message);
        System.out.println("Alert sent at " + now);
    }
    
    /**
     * converts a text list of email addresses into InternetAddress objects.
     * 
     */
    static InternetAddress[] parseRecipients(String raw) throws Exception{
        List<InternetAddress> list = new ArrayList<>();
        
        //Allow either commas or semicolons between multiple email address.
        for(String part : raw.split("[,;]")){
            String trimmed = part.trim();
            if(!trimmed.isEmpty()){
                list.add(new InternetAddress(trimmed));
            }
        }
        
        return list.toArray(new InternetAddress[0]);
    }
    
    /**
     * Replaces supported placeholder tokens in email text.
     * 
     * for example, "Alert at ${now}" becomes "Alert at 2026-05-14 09:30:45"
     */
    static String applyTokens(String input, String now){
        if(input == null){
            return "";
        }
        
        //Currently the app supports one token
        return input.replace("${now}", now);
    }
    
    /**
     * Helper method used by validateConfig()
     * 
     * It throws an error if a required key is missing or blank
     */
    static void require(Properties config, String key){
        String value = config.getProperty(key);
        if(value == null || value.trim().isEmpty()){
            throw new IllegalArgumentException("Missing config value: " + key);
        }
    }
    
    /**
     * Reads an integer from config.properties
     * 
     * If the key does not exist, the fallback value is returned.
     */
    static int getInt(Properties config, String key, int defaultValue){
        String raw = config.getProperty(key);
        if(raw == null || raw.trim().isEmpty()){
            return defaultValue;
        }
        return Integer.parseInt(raw.trim());
    }
    
    /**
     * reads a true/false value from config.properties.
     * 
     * Boolean.parseBoolean return true only when the text is "true",
     * ignoring the uppercase/lowercase. Any other text becomes false.
     */
    static boolean getBool(Properties config, String key, boolean defaultValue){
        String raw = config.getProperty(key);
        if(raw == null || raw.trim().isEmpty()){
            return defaultValue;
        }
        
        return Boolean.parseBoolean(raw.trim());
    }
    
    /**
     * Starts the repeating email scheduler.
     * 
     * The scheduler waits initialDelaySeconds, sends the first email,
     * then repeat every intervalMinutes.
     */
    static ScheduledExecutorService startScheduler(Session session, Properties config, int intervalMinutes, int initialDelaySeconds){
        //A single-thread scheduler runs one email-sending task at a time.
        //This avoids two emails being send at the exact same amount by this app.
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        
        //The scheduled task catches errorsso one failed email does not stop future emails.
        //Runnable means "a block of code that can be run later."
        Runnable task = () ->{
            try{
                sendEmail(session, config);
            }catch(Exception e){
                //Print the error but keep the scheduler alive for next attempt.
                System.err.println("Failed to send alert: " + e.getMessage());
                e.printStackTrace();
            }
        };
        
        // run once after the initial delay, then repeat after every interval.
        // The delay and period are both passed in seconds because the last argument is TimeUnit.SECONDS.
        scheduler.scheduleAtFixedRate(task, 
                initialDelaySeconds,
                TimeUnit.MINUTES.toSeconds(intervalMinutes),
                TimeUnit.SECONDS);
        
        // shut down the scheduler cleanly when the user stops the program.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> scheduler.shutdownNow()));
        return scheduler;
    }
}
