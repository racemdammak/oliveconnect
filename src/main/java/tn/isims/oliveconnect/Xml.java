package tn.isims.oliveconnect;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Marshaller;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;
import tn.isims.oliveconnect.xml.ObjectFactory;

import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

final class Xml {
    static final ObjectFactory FACTORY = new ObjectFactory();
    private final JAXBContext context;
    private final Schema schema;

    Xml() throws JAXBException, SAXException {
        context = JAXBContext.newInstance(ObjectFactory.class);
        var factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        schema = factory.newSchema(Xml.class.getResource("/xml/oliveconnect.xsd"));
    }

    static byte[] resource(String path) throws IOException {
        try (InputStream input = Xml.class.getResourceAsStream(path)) {
            if (input == null) {
                throw new IOException("Ressource introuvable : " + path);
            }
            return input.readAllBytes();
        }
    }

    Document document(byte[] content) {
        try {
            var factory = DocumentBuilderFactory.newDefaultNSInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler() {
                @Override
                public void fatalError(org.xml.sax.SAXParseException error) throws SAXException {
                    throw error;
                }
            });
            return builder.parse(new ByteArrayInputStream(content));
        } catch (IOException | SAXException error) {
            throw new IllegalArgumentException("XML illisible : " + error.getMessage(), error);
        } catch (ParserConfigurationException error) {
            throw new IllegalStateException(error);
        }
    }

    <T> T read(Node node, String root, Class<T> type) {
        try {
            var unmarshaller = context.createUnmarshaller();
            unmarshaller.setSchema(schema);
            JAXBElement<T> result = unmarshaller.unmarshal(node, type);
            if (!result.getName().equals(new QName(root))) {
                throw new IllegalArgumentException("Racine XML attendue : " + root + ".");
            }
            return result.getValue();
        } catch (JAXBException error) {
            throw invalid(error);
        }
    }

    byte[] write(JAXBElement<?> value) {
        try {
            var marshaller = context.createMarshaller();
            marshaller.setSchema(schema);
            marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
            marshaller.setProperty(Marshaller.JAXB_NO_NAMESPACE_SCHEMA_LOCATION, "oliveconnect.xsd");
            var output = new ByteArrayOutputStream();
            marshaller.marshal(value, output);
            return output.toByteArray();
        } catch (JAXBException error) {
            throw invalid(error);
        }
    }

    private static IllegalArgumentException invalid(JAXBException error) {
        Throwable diagnostic = error.getLinkedException() == null ? error : error.getLinkedException();
        return new IllegalArgumentException("XML invalide selon oliveconnect.xsd : " + diagnostic.getMessage(), error);
    }

    static List<Element> select(Node node, String expression) {
        try {
            var xpath = XPathFactory.newDefaultInstance().newXPath();
            var result = (NodeList) xpath.evaluate(expression, node, XPathConstants.NODESET);
            List<Element> elements = new ArrayList<>(result.getLength());
            for (int i = 0; i < result.getLength(); i++) {
                elements.add((Element) result.item(i));
            }
            return elements;
        } catch (XPathExpressionException error) {
            throw new IllegalStateException(error);
        }
    }

    static Element byId(Document document, String expression, String id) {
        try {
            var xpath = XPathFactory.newDefaultInstance().newXPath();
            xpath.setXPathVariableResolver(variable -> id);
            Element match = (Element) xpath.evaluate(expression + "[@id = $id]", document, XPathConstants.NODE);
            if (match == null) {
                throw new IllegalArgumentException("L’enregistrement sélectionné est introuvable.");
            }
            return match;
        } catch (XPathExpressionException error) {
            throw new IllegalStateException(error);
        }
    }

    static byte[] utf8(String text) {
        return text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
}
