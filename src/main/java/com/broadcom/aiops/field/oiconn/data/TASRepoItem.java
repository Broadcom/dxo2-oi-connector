package com.broadcom.aiops.field.oiconn.data;

import java.util.*;

import org.slf4j.*;

import com.broadcom.aiops.field.utils.Utils;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

public class TASRepoItem {
	static Logger logger = LoggerFactory.getLogger(TASRepoItem.class);

	private TASVertex tasVertex;
	private PolledInvItem rawInvItem;
	
	public TASRepoItem( TASVertex vertex, PolledInvItem item ) {
		tasVertex = vertex;
		rawInvItem = item;
	}
	
	public TASVertex getVertex() {
		return tasVertex;
	}
	
	public PolledInvItem getPolledItem() {
		return rawInvItem;
	}
	
	void setVertex( TASVertex vertex ) {
		tasVertex = vertex;
	}
	
	void setPolledItem( PolledInvItem item ) {
		rawInvItem = item;
	}
}
 
