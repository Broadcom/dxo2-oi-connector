package com.broadcom.aiops.field.oiconn.data;

import java.util.*;

import org.slf4j.*;

import com.broadcom.aiops.field.datautils.*;

public class TASQPayload {
	static Logger logger = LoggerFactory.getLogger(TASQPayload.class);

	String product;
	PolledInvItem dataItem;
	WritableJsonObject normalizedPayload;
	TASInvRepo tasRepo;
	
	public TASQPayload( String _product, PolledInvItem item, WritableJsonObject payload, TASInvRepo repo ) {
		product = _product;
		dataItem = item;
		normalizedPayload = payload;
		tasRepo = repo;
	}
	
	public String getProduct() {
		return product;
	}
	
	public PolledInvItem getItem() {
		return dataItem;
	}
	
	public WritableJsonObject getPayload() {
		return normalizedPayload;
	}
	
	public TASInvRepo getTASRepo() {
		return tasRepo;
	}
	
}
 
