package com.broadcom.aiops.field.oiconn.data;

import java.util.*;
import java.util.concurrent.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.data.nass.*;

public class PolledInvItem implements IMdrData {
	
	public static Logger logger = LoggerFactory.getLogger( PolledInvItem.class );
	
	private PolledInvRepo invRepo;   // Link to parent repo
	private String mdrName, mdrType, mdrUniqueId, itemName;
	private String oiType = null;
	private JsonObject polledPayload;
	private MdrInvType typeObj;
	
	private String keyValue;

	protected Map<String,String> addAttrs = new HashMap<String,String>();
	protected TASVertex vertex;
	protected Map<String,Metric> metricMap = new ConcurrentHashMap<String, Metric>();
	protected boolean needsRegFlag;
	
	public PolledInvItem( String sourceProduct, MdrInvType type, JsonNode node, PolledInvRepo repo ) throws InvalidDataException {
		invRepo = repo;
		typeObj = type;
		mdrName = sourceProduct;
		mdrType = type.getType();
		needsRegFlag = true;
		
		polledPayload = new JsonObject( (ObjectNode) node );
		
		// JsonObj will throw InvalidDataException if these are missing
		keyValue = polledPayload.get( typeObj.getKeyAttr(), true );
		itemName = polledPayload.get( typeObj.getNameAttr(), true );
		
		if ( keyValue == null )
			throw new InvalidDataException( "Key value (" + typeObj.getKeyAttr() + ") is null - unable to create item" );
		if ( itemName == null )
			throw new InvalidDataException( "Name value (" + typeObj.getNameAttr() + ") is null - unable to create item" );
	}
	
	public Metric addMetric( String mdrMetricName, Metric metric ) {
		metricMap.put( mdrMetricName, metric );
		
		return metric;
	}
	
	public PolledInvItem update( PolledInvItem newItem ) {
		polledPayload.setNode( newItem.polledPayload.getNode() );
		
		String newName = polledPayload.get( typeObj.getNameAttr() );
		if ( newName != null && !newName.equals( itemName )) {
			itemName = newName;
			needsRegFlag = true;
		}
		
		return this;
	}
	
	public Metric getMetric( String mdrMetricName ) {
		return metricMap.get( mdrMetricName );
	}
	
	public String getMdrName() {
		return mdrName;
	}
	
	public String getMdrType() {
		return mdrType;
	}
	
	public String getKey() {
		return keyValue;
	}
	
	public String getName() {
		return itemName;
	}
	
	public String getJson() {
		return polledPayload.getNode().toString();
	}
	
	public TASVertex getVertex() {
		return vertex;
	}
	
	public void setVertex( TASVertex v ) {
		vertex = v;
	}
	
	public JsonObject getPayload() {
		return polledPayload;
	}
	
	public void clearRawData() {
		polledPayload = null;
	}
	
	public boolean needsReg() {
		return needsRegFlag;
	}
	
	public void clearRegFlag() {
		needsRegFlag = false;
	}
	
	public void setOIType( String type ) {
		oiType = type;
	}
	
	public String getOIType() {
		return oiType;
	}
	
	public void addAttr( String key, String value ) {
		addAttrs.put( key, value );
	}
	
	public Map<String,String> getAddAttrs() {
		return addAttrs;
	}
	
}
