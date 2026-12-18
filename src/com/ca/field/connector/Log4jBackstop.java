package com.ca.field.connector;

import java.lang.Thread.UncaughtExceptionHandler;

import org.apache.log4j.*;

public class Log4jBackstop implements UncaughtExceptionHandler {

	private static Logger logger = Logger.getLogger( Log4jBackstop.class );
	
	@Override
	public void uncaughtException(Thread t, Throwable ex) {
		logger.error( "Uncaught Exception in thread " + t.getName(), ex);
	}

}
