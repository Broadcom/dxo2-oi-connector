package com.broadcom.aiops.field.oiconn.data;

import java.util.*;

import com.fasterxml.jackson.databind.node.ObjectNode;

public class InvUtils {

	public InvUtils() {
		// TODO Auto-generated constructor stub
	}
	
	public static void copyAttrs( ObjectNode srcNode, ObjectNode targetNode, String attrList ) {
		List<String> attrs = null;
		
		if ( attrList != null )
			attrs = Arrays.asList( attrList.split( "," ) );
		
		copyAttrs( srcNode, targetNode, attrs );
	}
	
	public static void copyAttrs( ObjectNode srcNode, ObjectNode targetNode, List<String> attrList ) {	
		if ( srcNode == null || srcNode.size() == 0 )
			return;

		if ( attrList == null || attrList.size() == 0 ) { 
			// Copy all attributes 
			Iterator<String> iter = srcNode.fieldNames();
			while ( iter.hasNext() ) {
				String attr = iter.next();
				targetNode.set( attr, srcNode.get( attr ) );
			}
		}
		else if ( attrList.size() == 1 && attrList.get(0).equals( "<<NONE>>" )) 
			return;
		else    // Copy only attributes in attrList	
			for ( String attr : attrList )
				targetNode.set( attr, srcNode.get( attr ));
	}

}
