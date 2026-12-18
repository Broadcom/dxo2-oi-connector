package com.broadcom.aiops.field.utils;

import java.lang.Thread.UncaughtExceptionHandler;

import org.apache.logging.log4j.*;

public class Log4jBackstop implements UncaughtExceptionHandler {

	private static Logger logger = LogManager.getLogger( Log4jBackstop.class );
	
	public void uncaughtException(Thread t, Throwable ex) {
		logger.error( "Uncaught Exception in thread " + t.getName(), ex);
	}

}