package com.ca.field.connector.smtp;

import java.util.*;
import java.io.*;

import javax.mail.*;
import javax.mail.search.*;
import javax.mail.internet.*;

import com.ca.field.connector.*;

import org.apache.log4j.*;

public class SMTPListener extends Thread {

	Logger logger = Logger.getLogger( getClass() );
	
	IMdrProcessor processor;
	String mailserver, protocol, user, pw;
	int port = -1;
	long pollInterval = 60000;
	Session mailSession;
	Store msgStore;
	Folder inbox;
	
	boolean shutdownFlag = false;
	
	public SMTPListener() {
	}
	
	public SMTPListener( IMdrProcessor _proc ) {
		processor = _proc;
	}

	public boolean initialize( String _server, String _protocol, String _user, String _pw, Integer _pollInterval, Integer _port ) {
		boolean retval = false;
		
		mailserver = _server;
		protocol = _protocol;
		user = _user;
		pw = _pw;
		
		if ( _port != null ) 
			port = _port;
		if ( _pollInterval != null )
			pollInterval = _pollInterval;
		
		retval = connect();
		
		return retval;
	}
	
	boolean connect() {
		boolean connected = false;
		
		logger.info ( "Connecting to " + mailserver + ", mailbox '" + user + "' using " + protocol );
		if ( port != -1 )
			logger.info( "Using non-standard port " + port );
		
		    Properties props = System.getProperties();
		    props.put("mail." + protocol + ".starttls.enable", "true");
		    //props.put("mail.debug", "true" );
	
		    // Get a Session object
		    mailSession = Session.getInstance(props, null);
		    //mailSession.setDebug(true);
		 
		try {
		    msgStore = mailSession.getStore( protocol );
		    msgStore.connect(mailserver, port, user, pw);
		    inbox = msgStore.getFolder( "INBOX" );
		    //inbox.open( Folder.READ_WRITE );
		    
		    connected = true;
		}
		catch ( NoSuchProviderException ex ) {
			logger.error( "Error connecting to " + protocol + " store on " + mailserver );
			logger.error( ex.getMessage() );
			logger.debug( ex );
		}
		catch ( MessagingException ex ) {
			logger.error( "Error connecting to mailbox " + user + " on " + mailserver );
			logger.error( ex.getMessage() );
			logger.debug( ex );
		}

		return connected;
	}
	
	void getNewMail() {
		try {
			logger.info( "Checking for new mail " );
		    inbox.open( Folder.READ_WRITE );
		    Message[] messages = inbox.search(
		            new FlagTerm(new Flags(Flags.Flag.SEEN), false));
	
		    if ( messages.length > 0 )
			    for ( Message message : messages ) {
			        logger.info ( 
			            "sendDate: " + message.getSentDate()
			            + " subject:" + message.getSubject() );
			        message.setFlag(Flags.Flag.DELETED, true );
			        
			        parseMessage( message );
			        
			    }
		    
		    else
		    	System.out.println( "No new mail found " );
		}
		catch ( MessagingException ex ) {
			 logger.error( "Error retreiving messages " + ex.getMessage() );
		}
		finally {
			try {
				inbox.close( true );
			}
			catch ( MessagingException ex ) {
				logger.error( "Error closing inbox" + ex.getMessage() );
			}
		}
	}
	
	void parseMessage( Message message ) {
	
		Map<String,String> map = new HashMap<String,String>();

		BufferedReader reader = null;
		String msgBody = null;
		
		try { 
			map.put( "Summary", message.getSubject() );
			msgBody = (String) ((MimeMessage) message).getContent();
			reader = new BufferedReader( new StringReader( msgBody ));
		
			StringBuffer msgBuf = new StringBuffer();
			String line, attr, value;
			int lineNum = 0;
			boolean inMsg = false;
			while ( ( line = reader.readLine() ) != null ) {
				if ( inMsg )
					msgBuf.append( System.getProperty("line.separator") ).append( line );
				else {
					int pos = line.indexOf( ':' );
					if ( pos == -1 ) 
						logger.debug( "Badly formatted line in mail - " + line );
					else {
						attr = line.substring(0, pos ).trim();
						if ( !attr.contains( " " ) ) {
							value = line.substring(pos+1).trim();
							if ( "message".equalsIgnoreCase( attr ) ) {
								inMsg = true;
								msgBuf.append( value );
							}
							else
								map.put( attr, value );
						}
						else
							logger.debug( "Malformed Attribute Name in mail - " + attr );
					}
				}
			}
			
			if ( msgBuf.length() > 0 )
				map.put( "Message", msgBuf.toString() );
			else
				map.put( "Message", msgBody );
			
			logger.debug( "Parsed map: " );
			for ( String key : map.keySet() )
				logger.debug( "'" + key + "' : '" + map.get( key ) + "'" );
		
	        // Now post the alert
	        try {
	        	logger.debug( "Posting SMTP Alert" );
	        	((ICIProcessor) processor).postAlert( map, false, false, null );
	        }
	        catch ( InvalidDataException ex ) {
	        	logger.error( ex.getMessage() );
	        }
		}
		catch ( Exception ex ) {
			logger.error( "Error parsing message body " + ex.getMessage() );
			map = null;
		}
	}
	
	public void run() {

		/*
		if ( !connect() )
			logger.error( "Unable to connect to mailbox - EMailListener not started" );
		*/
		
		try {
			while ( !shutdownFlag ) {
				while ( !msgStore.isConnected() && !shutdownFlag ) {
					if ( !connect() ) {
						try {
							wait( pollInterval );
						}
						catch ( InterruptedException ex ) {}
					}
				}
				
				getNewMail();
			
				synchronized( this ) {
					try {
						wait( pollInterval );
					}
					catch ( InterruptedException ex ) {}
				}
			}
		}
		finally {
			logger.info( "Exiting SMTP Listener thread - shutdownflag = " + shutdownFlag );
		}
	}
	
	public void setPollInterval( int secs ) {
		pollInterval = secs * 1000;
	}
	
	public synchronized void shutdown() {
		shutdownFlag = true;
		logger.info( "EMailListener received shutdown msg" );
		notify();
	}
	
	/**
	 * @param args
	 */
	public static void main(String[] args) {
		// TODO Auto-generated method stub
		
		Integer port = null, pollInterval = null;
		if ( args.length > 4 ) { 
			pollInterval = Integer.parseInt( args[4] );
			if ( args.length > 5 )
				port = Integer.parseInt( args[5] );
		}
		
		SMTPListener listener = new SMTPListener();
	
		if ( listener.initialize( args[0], args[1], args[2], args[3], pollInterval, port ))
				listener.start();
		
		try {
			Thread.sleep( 600000 );
			listener.shutdown();
			listener.join();
		}
		catch ( InterruptedException ex ) {}
	}

}
