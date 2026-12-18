package com.broadcom.aiops.field.oiconn.data;

import com.broadcom.aiops.field.oiconn.normalize.*;

public class PolledPayload {

	String product;
	IMdrData dataItem;
	DataCategory dataCategory;
	NormalizeConfig normCfg; 
	TASInvRepo tasRepo;
	
	public PolledPayload( String _product, DataCategory cat, IMdrData item, NormalizeConfig config, TASInvRepo repo ) {
		product = _product;
		dataItem = item;
		dataCategory = cat;
		normCfg = config;
		tasRepo = repo;
	}
	
	public String getProduct() {
		return product;
	}
	
	public IMdrData getItem() {
		return dataItem;
	}
	
	public DataCategory getCategory() {
		return dataCategory;
	}

	public NormalizeConfig getNormalization() {
		return normCfg;
	}
	
	public TASInvRepo getTASRepo() {
		return tasRepo;
	}
	
}
