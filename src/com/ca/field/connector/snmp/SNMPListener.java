package com.ca.field.connector.snmp;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Vector;

import javax.print.attribute.standard.Severity;

import java.util.UUID;

import org.snmp4j.*;
import org.snmp4j.mp.*;
import org.snmp4j.smi.*;
import org.snmp4j.security.*;
import org.snmp4j.transport.*;
import org.snmp4j.util.*;

import org.apache.log4j.*;

import com.ca.field.connector.*;

public class SNMPListener extends Thread implements CommandResponder {

	Logger logger = Logger.getLogger( getClass() );

	Snmp snmp;
	IMdrProcessor processor;
	SNMPConfig snmpConfig;
	boolean shutdownFlag = false, isInitialized = false;
	
	public SNMPListener() {
	}
	
	public boolean initialize( IMdrProcessor _proc, SNMPConfig _config, String bindAddr, int port ) {
		boolean retval = false;
		processor = _proc;
		snmpConfig = _config;
		
        ThreadPool threadPool = ThreadPool.create("Trap", 4);
        MultiThreadedMessageDispatcher dispatcher = new MultiThreadedMessageDispatcher(threadPool, new MessageDispatcherImpl());
        String listenAddressString = "udp:" + bindAddr + "/" + port;
        Address listenAddress = GenericAddress.parse(listenAddressString);
        logger.info("SNMPListner listen address is " + listenAddressString);
        TransportMapping transport;
        
        try {
	        transport = new DefaultUdpTransportMapping((UdpAddress)listenAddress);
	
	        snmp = new Snmp(dispatcher, transport);
	        snmp.addCommandResponder(this);
	        snmp.getMessageDispatcher().addMessageProcessingModel(new MPv1());
	        snmp.getMessageDispatcher().addMessageProcessingModel(new MPv2c());
	        snmp.getMessageDispatcher().addMessageProcessingModel(new MPv3());
	        USM usm = new USM(SecurityProtocols.getInstance(),
	                          new OctetString(((MPv3)snmp.getMessageProcessingModel(MessageProcessingModel.MPv3)).createLocalEngineID()),
	                          0);
	        SecurityModels.getInstance().addSecurityModel(usm);
	        snmp.listen();
	       
	        isInitialized = true;
	        retval = true;
        }
        catch (IOException ex) {
        	logger.error( "Unable to Initialize SNMP Listener" + ex.getMessage(), ex);
        }
		
        return retval;
	}
	
    public void processPdu(CommandResponderEvent event)
    {
        PDU pdu = event.getPDU();
        String sendingAddress = event.getPeerAddress().toString();
        int trapType;
        
        logger.info("SNMPListener Processing trap from" + sendingAddress);
        if ( pdu instanceof PDUv1 )
        	trapType = 1;
        else if ( pdu instanceof ScopedPDU ) 
        	trapType = 3;
        else
        	trapType = 2;
        logger.debug( "Trap Version " + trapType );


        int index = sendingAddress.indexOf( '/' );
        if ( index > 0 )
        	sendingAddress = sendingAddress.substring(0, index);
        String community = new String( event.getSecurityName() );
       
        //TODO Add SNMPv3 Support
        if ( trapType == 3 ) 
        	logger.error( "SNMPv3 traps not yet supported" );
        else
        	processTrap(pdu, trapType, sendingAddress, community);
    }

    void processTrap( PDU pdu, int trapType, String sendingAddress, String community ) {
    	
    	Map<String,String> attrMap = new HashMap<String,String>();
    	VariableBinding[] varBinds = pdu.toArray();
    	
    	// Put basic snmp data into map
    	if ( trapType == 1 ) {
    		PDUv1 v1pdu = ( PDUv1 ) pdu;
    		attrMap.put( "snmp_enterprise", v1pdu.getEnterprise().toString() );
    		attrMap.put( "snmp_genericTrap", Integer.valueOf( v1pdu.getGenericTrap() ).toString() );
    		if ( v1pdu.getGenericTrap() == 6 )
    			attrMap.put( "snmp_specificTrap" , Integer.valueOf( v1pdu.getSpecificTrap() ).toString() );
    		attrMap.put( "snmp_agent", v1pdu.getAgentAddress().toString());
    	}
    	else {
    		attrMap.put( "snmp_agent", sendingAddress );
    		attrMap.put( "snmp_pdutype", Integer.valueOf( pdu.getType()).toString() );
    		//attrMap.put( "snmp_enterprise", varBinds[1].getVariable().toString() );
    		attrMap.put( "snmp_enterprise", varBinds[0].getVariable().toString() );
    	}
    	
    	attrMap.put( "snmp_community", community );
    	attrMap.put( "snmp_errorStatus", pdu.getErrorStatusText());
    	attrMap.put( "snmp_errorIndex", Integer.valueOf( pdu.getErrorIndex() ).toString() );
    	
        // Convert the array of varbind oid, value pairs into a map
        // to simplify processing
        Map<String, String> varbindMap = new HashMap<String, String>();
        logger.debug("Trap values received:");

        for (VariableBinding vb : varBinds ) {
            varbindMap.put(vb.getOid().toString(), vb.getVariable().toString());
            if (logger.isDebugEnabled()) {
                logger.debug("oid " + vb.getOid().toString() + " value " + vb.getVariable().toString());
            }
        }
        
        // Find SNMP Source based upon enterprise
        String enterprise = attrMap.get( "snmp_enterprise" );
        if ( enterprise != null ) { 
	        logger.debug( "Trap enterprise = " + enterprise );
        }
        else {
        	logger.debug( "snmp_enterprise missing from trap - unable to process" );
        	return;
        }

        if ( snmpConfig == null ) { 
        	logger.error( "snmpConfig is null" );
        	Thread.dumpStack();
        }
        
        SNMPSource snmpSrc = snmpConfig.getSource( enterprise );
    	if ( snmpSrc == null ) {
        	logger.error( "No configured SNMP Source found for enterprise '" + enterprise + "'" );
        	return;
    	}
    	else
        	logger.debug( "snmp source = " + snmpSrc.getTag() );

        
        // Some basic attributes for the map that can be used in policy if needed
        attrMap.put( "casource", "postAlert" );
        attrMap.put( "snmpsource", snmpSrc.getTag() );
        
        // Add an alertGUID
    	UUID alertGuid = UUID.randomUUID();
 	    attrMap.put( "alertGUID" , alertGuid.toString() );

        // Now map OIDs in trap to user or USM attrs based upon config
        String fullOID, attrName, value;
        Map<String,String> oidMap = snmpSrc.getOidMap();
        for ( String oidStr : oidMap.keySet() ) {
        	value = varbindMap.get( oidStr );
        	if ( value != null ) 
        		attrMap.put( oidMap.get( oidStr ), value );
        	else
        		logger.debug( "OID " + oidStr + " not present in trap" );
        }
        
        // Now add unmapped varbinds into map with their generic OID-based names
        for ( String vb : varbindMap.keySet() )
        	if ( oidMap.get( vb ) == null )
        		attrMap.put( "varbind-" + vb, varbindMap.get( vb ));
        
        try {
	        // Special Processing for CA APM
	        if ( snmpSrc.getTag().equals( "CAAPM" ))
	        	if ( !APMAlertProcessor.translateAPMAlert( attrMap ) )
	        		attrMap = null;  // Test trap received from APM
	        
	        if ( attrMap != null ) {
		        // Now post the alert
		        try {
		        	logger.debug( "Posting SNMP Alert for " + snmpSrc.getTag() );
		        	//JJM 2024-09-10 - Send SNMP Source Tag as evtsource for normalization processing
		        	((ICIProcessor) processor).postAlert( attrMap, false, false, snmpSrc.getTag() );
		        }
		        catch ( InvalidDataException ex ) {
		        	logger.error( ex.getMessage() );
		        }
	        }
        }
        catch ( RuntimeException ex ) {
        	logger.error( "Runtime Exception logged - ", ex);
        	throw ex;
        }
        	
    }
    
    public void run() {
   
    	if ( !isInitialized ) {
    		logger.error( "Must initialize Listener before starting" );
    		return;
    	}
    	    	
    	while (!shutdownFlag) {
    		
    		try { 
    			synchronized(this) {
    				wait();
    			}
    		}
    		catch ( Exception ex ) {
    			if (!(ex instanceof InterruptedException) )
    				logger.error( ex );
    		}
    	}
    	
    	try {
    		snmp.close();
    	}
    	catch ( IOException ex ) {
    		logger.error( "Error closing SNMP Listener", ex );
    	}
    }

    public void shutdown() {
    	shutdownFlag = true;
    	notify();
    }
	
	/**
	 * @param args
	 */
	public static void main(String[] args) {
        PropertyConfigurator.configure( "log4j.properties");
		
		SNMPListener listener = new SNMPListener();
		
		listener.initialize( null, null, "0.0.0.0", 162 );
		listener.start();
		
		while (true) {
			try {
				System.out.println( new java.util.Date() + ": Heartbeat" );
				Thread.sleep(60000);
			}
			catch (InterruptedException ex) {}
		}
		
	}

}
