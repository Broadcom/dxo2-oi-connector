package com.ca.field.connector;

import java.util.*;
import org.jdom2.Element;

public interface ICIProcessor {
	public void postAlert( Element root, UUID alertGuid ) throws InvalidDataException;
	public void postAlert( Map<String,String> map, boolean ciOnly, boolean alertOnly, String evtSource ) throws InvalidDataException;
	public void postCI( Map<String,String> map, UUID ciGuid ) throws InvalidDataException;
	public void postCIBatch( Collection<Map<String,String>> ciBatch );
	public void enhanceCI( Map<String,String> map );
}
