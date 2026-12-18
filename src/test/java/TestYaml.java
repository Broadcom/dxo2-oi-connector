
import java.io.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.dataformat.yaml.*;

public class TestYaml {

	public static void main(String[] args) throws Exception {
		ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
		File configFile = new File("connector-config.yml");
		JsonNode rootNode = mapper.readTree( configFile );
		
		JsonNode oiNode = rootNode.get( "oiconfig" );
		
		System.out.println( "postok = " + oiNode.get( "postok" ).asBoolean() );
		System.out.println( "taskey = " + oiNode.get( "tastoken" ).asText() );
		
	
	}

}
