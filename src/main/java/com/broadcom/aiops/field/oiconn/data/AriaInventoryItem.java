package com.broadcom.aiops.field.oiconn.data;

import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.data.*;

public class AriaInventoryItem extends PolledInvItem {
	static Logger logger = LoggerFactory.getLogger(AriaInventoryItem.class);

	private static final Map<String,String> TYPE_MAP;

	static {
		Map<String,String> tempMap = new HashMap<String,String>();
		tempMap.put( "HostSystem", "HOST" );
		tempMap.put( "VirtualMachine", "VirtualMachine" );
		tempMap.put( "ClusterComputeResource", "VMwareCluster" );
		tempMap.put( "Datacenter", "VMWareDatacenter" );
		tempMap.put( "VCenter", "VCenter" );
		TYPE_MAP = Collections.unmodifiableMap( tempMap );
	}
	
	String mdrType, oiType;
	String mdrId, name;
	JsonNode rawObj;
	
	public AriaInventoryItem( String type, String _id, String _name, JsonNode item ) throws InvalidDataException {
		super( "VMware", MdrInvType.get( type, "VMware" ), item, null );
		
		MdrInvType mdrEnumType = MdrInvType.get( type, "VMware" );
		
		mdrType = type;
		name = _name;
		oiType = TYPE_MAP.get( mdrType );
		if ( oiType == null )
			oiType = mdrType;
		rawObj = item;
		mdrId = _id;
	}
	
	public String getName() {
		return name;
	}
	
	public String getId() {
		return mdrId;
	}
	
	public TASVertex getVertex() {
		return vertex;
	}
	
	public String getVertexId() {
		if ( vertex != null )
			return vertex.getId();
		else
			return null;
	}
	
	public JsonNode getRawJson() {
		return rawObj;
	}
	
	public void setVertex( TASVertex v ) {
		vertex = v;
	}
	
	public void initVertex( String product, boolean addType ) {
		String vertexId = "CUSTOM:";
		if ( product != null )
			vertexId += product + ":";
		if ( addType ) 
			vertexId += oiType + ":";
		vertexId += mdrId;
		vertex = new TASVertex( mdrId, name, oiType );
		vertex.setId( vertexId );
		if ( product != null )
			vertex.addAttr( "product", "VMWare" );
		vertex.addAttr( "mdrtype", mdrType );
		vertex.addAttr( "mdrid", mdrId );
		logger.debug( "Initialized Vertex " + vertex );
		
	}
	
}
 
