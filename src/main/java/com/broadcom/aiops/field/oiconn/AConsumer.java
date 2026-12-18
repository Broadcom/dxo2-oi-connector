package com.broadcom.aiops.field.oiconn;

import java.util.*;
import java.util.concurrent.*;

import org.slf4j.*;

import com.broadcom.aiops.field.utils.Utils;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.data.*;
import com.broadcom.aiops.field.oiconn.data.IInvRepo;
import com.broadcom.aiops.field.oiconn.data.PolledPayload;
import com.broadcom.aiops.field.oiconn.normalize.NormalizeConfig;

public abstract class AConsumer implements IConsumer {
	static Logger logger = LoggerFactory.getLogger(AConsumer.class);

	protected ConsumerConfig config;

	protected JsonObject settingsObj;
	protected Thread threadObject;

	protected IInvRepo invRepo;
	protected TASInvRepo tasRepo;

	protected BlockingQueue<PolledPayload> processQ;
	protected Set<String> toNormalizer;    // Shared among polling code that batches items before flushing to the normalizer queue

	public AConsumer( ConsumerConfig _config ) {
		config = _config;
		settingsObj = config.getSettings();
		invRepo = config.getRepo();
		tasRepo = new TASInvRepo();
	}	
	
	@Override
	abstract public void run();

	@Override
	abstract public boolean initialize();

	public void setThread( Thread t ) {
		threadObject = t;
	}
	
	public Thread getThread() {
		return threadObject;
	}
	
	@Override
	public JsonObject getSettings() {
		// TODO Auto-generated method stub
		return config.getSettings();
	}
	
	protected void pollTopology() {
		// Subclasses should implement this message
	}

	/*
	 * Sends data to the normalizer for a specific item type from the repo.
	 * Caller assumes responsibility for putting the desired keys in the toNormalizer set.
	 *
	 * @param mdrType - Data type to send from the repo
	 * @param normCfg - the normalization rules for the collector
	 */
	protected void sendToNormalizer( String mdrType, NormalizeConfig normCfg ) {
		int itemCnt = 0;
		for ( String key : toNormalizer ) {
			PolledInvItem item = invRepo.getItem( mdrType, key );
			PolledPayload payload = new PolledPayload( config.getProduct(), DataCategory.INVENTORY, item, normCfg, tasRepo );

			long timeWait = 10;
			int waitCnt = 0;
			try {
				while ( !processQ.offer( payload, timeWait, TimeUnit.SECONDS )) {
					logger.warn( "Waiting for processor queue" );
					if ( ++waitCnt > 5 )
						timeWait *= 2;
				}
				++itemCnt;
			}
			catch ( InterruptedException ex ) {
				logger.warn( "Thread interrupted. " + item.getName() + " not added to queue" );
			}
		}

		logger.info( itemCnt + " items of type " + mdrType + " added to normaliztion queue" );
	}

}
