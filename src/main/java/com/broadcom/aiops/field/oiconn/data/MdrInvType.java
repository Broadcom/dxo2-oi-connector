package com.broadcom.aiops.field.oiconn.data;

import java.util.*;
import java.util.concurrent.*;

import org.slf4j.*;

public class MdrInvType {
	public static Logger logger = LoggerFactory.getLogger(MdrInvType.class);
	
	private static Map<String,MdrInvType> typeMap = new ConcurrentHashMap<String,MdrInvType>();
	
	String sourceMdr, typeName, keyAttr, nameAttr;
	boolean productInVertexKey;
	
	private MdrInvType( String type, String product ) {
		sourceMdr = product;
		typeName = type;
		typeMap.put( product + ":" + type, this );
	}
	
	public static MdrInvType register( String type, String product, String keyAttr, String nameAttr, boolean prodInKey ) {
		MdrInvType typeObj = get( type, product );
		
		if ( typeObj == null ) {
			logger.info( "Registering type '" + type + "' for product " + product + "'" );
			typeObj = new MdrInvType( type, product );
			typeObj.setKeyAttr( keyAttr );
			typeObj.setNameAttr( nameAttr );
			typeObj.setProductInVertexKey( prodInKey );
		}
		
		return typeObj;
	}
	
	
	public static MdrInvType get( String type, String product ) {
		return typeMap.get( product + ":" + type );
	}
	
	public String getType() {
		return typeName;
	}
	
	public void setKeyAttr( String attrName ) {
		keyAttr = attrName;
	}
	
	public String getKeyAttr() {
		return keyAttr;
	}
	
	public void setNameAttr( String attrName ) {
		nameAttr = attrName;
	}
	
	public String getNameAttr() {
		return nameAttr;
	}
	
	public void setProductInVertexKey( boolean val ) {
		productInVertexKey = val;
	}
	
	public boolean getProductInVertexKey() {
		return productInVertexKey;
	}
}
 
