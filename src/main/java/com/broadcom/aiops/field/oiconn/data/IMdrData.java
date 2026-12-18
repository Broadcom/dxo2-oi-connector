package com.broadcom.aiops.field.oiconn.data;

import java.util.*;

import com.broadcom.aiops.field.datautils.*;

import org.slf4j.*;

public interface IMdrData {
	public String getMdrType();
	public String getOIType();
	public String getKey();
	public String  getName();
	public JsonObject getPayload();
	public void clearRawData();
	public Map<String,String> getAddAttrs();
}
 
