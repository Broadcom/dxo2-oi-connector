package com.ca.field.connector.data;

import java.io.*;
import java.util.*;

import javax.xml.stream.*;

import org.apache.log4j.Logger;
import org.jdom2.*;
import org.jdom2.input.*;

public class XMLResultSet extends StreamResultSet {

	static final XMLInputFactory factory = XMLInputFactory.newInstance();
	Logger logger = Logger.getLogger( getClass() );
	boolean hasMoreData = true;
	String elementFilter = null;
	
	XMLStreamReader xmlReader;
	StAXStreamBuilder builder = new StAXStreamBuilder();
	
	public XMLResultSet(BufferedReader reader) throws XMLStreamException {
		super(reader);
		initXMLReader();
	}

	public XMLResultSet(String cFileName) throws FileNotFoundException, XMLStreamException {
		super(cFileName);
		initXMLReader();
	}

	public XMLResultSet(File file) throws FileNotFoundException, XMLStreamException {
		super(file);
		initXMLReader();
	}
	
	public void setFilter( String filter ) {
		elementFilter = filter;
		logger.debug( "Element filter = '" + elementFilter + "'" );
	}
	
	
	public Map<String, String> next() throws MdrResultSetException {
		Map<String,String> map = null;

		try {
			Element ci = null;
			String elementType;
			
			while( hasMoreData && xmlReader.hasNext() ) {
				ci = ( Element ) builder.fragment( xmlReader );
			
				if ( elementFilter == null ) 
					break;
				
				if ( elementFilter.equalsIgnoreCase( ci.getName() ))
					break;
				else {
					logger.debug( "Element type '" + ci.getName() + "' does not match filter" );
					ci = null;
				}

				xmlReader.nextTag();
				
				// The next tag should always be another start element, if not, we're at the end of the enclosing root and we're done
				if ( !xmlReader.isStartElement() )
					hasMoreData = false;
			}
				
			while ( ci != null ) {
				String elemType = ci.getName();
				logger.debug( "Processing XML Element: " + ci.getName());
				
				List<Element> mapEntries = ci.getChildren( "property" );
				
				if ( !( "CI".equals( elemType ) || "RELATIONSHIP".equalsIgnoreCase( elemType ) ) ) {
					logger.error( "Invalid XML Tag " + elemType + " encountered - skipping" );
					break;
				}
				
				map = new HashMap<String,String>();
				for ( Element property : mapEntries ) 
					map.put( property.getAttributeValue( "tag" ), property.getAttributeValue( "value" ) );
				
				// Generate MdrElementID for relationship
				if ( "RELATIONSHIP".equalsIgnoreCase( elemType ) && map.get( "MdrElementID" ) == null )
					map.put( "MdrElementID", map.get( "SourceMdrElementID" ) + ":" + map.get( "TargetMdrElementID" ) + ":" + 
							                 map.get( "ScopeMdrElementID" ) + ":" + map.get( "Semantic" ) );
				
				logger.debug( " map = " + map );
				
				xmlReader.nextTag();
				
				// The next tag should always be another start element, if not, we're at the end of the enclosing root and we're done
				if ( !xmlReader.isStartElement() )
					hasMoreData = false;
				
				break;
			}
			
			if ( ci == null )
				logger.debug( "Returning null map" );
		}
		catch ( XMLStreamException ex ) {
			throw new MdrResultSetException( ex );
		}
		catch ( JDOMException ex ) {
			throw new MdrResultSetException( ex );
		}
		
		return map;
	}

	void initXMLReader() throws XMLStreamException {
		xmlReader = factory.createXMLStreamReader( srcReader );

		// Position to the 2nd START_ELEMENT event which will bypass the root element
		while ( !xmlReader.isStartElement() )
			xmlReader.next();
		
		logger.debug( "Root Element : " + xmlReader.getLocalName() );
		
		xmlReader.next();
		while ( !xmlReader.isStartElement() )
			xmlReader.next();
		
		logger.debug( "First Element " + xmlReader.getLocalName() );
	}
	
}
