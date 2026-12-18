package com.broadcom.aiops.field.oiconn.data;

import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.Utils;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

public class AlarmItem implements IMdrData {
	static Logger logger = LoggerFactory.getLogger(AlarmItem.class);

	private JsonObject polledPayload;
	private MdrInvType typeObj;
	private Map<String,String> addAttrs = new HashMap<String,String>();
	
	public AlarmItem( ObjectNode node) {
		polledPayload = new JsonObject( node );
	}

	@Override
	public String getMdrType() {
		return "Alarm";
	}

	@Override
	public String getKey() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public String getName() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public JsonObject getPayload() {
		return polledPayload;
	}

	@Override
	public void clearRawData() {
		// TODO Auto-generated method stub

	}
	
	@Override
	public String getOIType() {
		return null;
	}
	
	@Override 
	public Map<String,String> getAddAttrs() {
		return addAttrs;
	}
}
 
