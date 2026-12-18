package com.ca.integration.eif;

public class MalformedEventException extends RuntimeException {

	public MalformedEventException(String message) {
		super("Malformed EIF Event Received, discarding: " + message);
		// TODO Auto-generated constructor stub
	}

	
}
