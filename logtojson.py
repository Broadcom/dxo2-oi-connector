import json
import re
import sys
import os

def process_json_file(input_file, output_file):
    """Read a file line by line, extract valid JSON objects, and write them as an array to a new file."""
    json_objects = []
    
    try:
        # Check if input file exists
        if not os.path.exists(input_file):
            print "Error: Input file '%s' does not exist." % input_file
            return
        
        # Read the input file line by line
        with open(input_file, 'r') as f:
            for line in f:
                # Skip empty lines
                if not line.strip():
                    continue
                
                # Find JSON object starting with '{' and ending with last '}' on the line
                match = re.search(r'\{.*\}', line)
                if match:
                    json_str = match.group(0)
                    try:
                        # Attempt to parse the JSON string
                        json_obj = json.loads(json_str)
                        json_objects.append(json_obj)
                    except ValueError:
                        # Skip invalid JSON
                        continue
        
        # Write valid JSON objects to output file as an array
        with open(output_file, 'w') as f:
            json.dump(json_objects, f, indent=4, sort_keys=True)
            
        print "Successfully wrote %d valid JSON objects to %s" % (len(json_objects), output_file)
        
    except IOError as e:
        print "Error reading/writing file: %s" % e
    except Exception as e:
        print "Unexpected error: %s" % e

if __name__ == "__main__":
    # Check if enough arguments are provided
    if len(sys.argv) != 3:
        print "Usage: python %s <input_file> <output_file>" % sys.argv[0]
        sys.exit(1)
    
    # Extract input and output filenames
    input_file = sys.argv[1]
    output_file = sys.argv[2]
    
    # Process the files
    process_json_file(input_file, output_file)