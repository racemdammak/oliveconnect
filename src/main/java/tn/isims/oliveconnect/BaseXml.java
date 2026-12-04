package tn.isims.oliveconnect;

import org.basex.api.client.LocalSession;
import org.basex.core.Context;
import org.basex.core.StaticOptions;
import org.basex.core.cmd.XQuery;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

final class BaseXml implements AutoCloseable {
    private static final String BASE = "OliveConnectWeb";
    private static final String DOCUMENT = "oliveconnect.xml";
    private final Context context;
    private final LocalSession session;

    BaseXml(Path home, byte[] initial) throws IOException {
        var options = new StaticOptions(false);
        options.set(StaticOptions.DBPATH, home.resolve("data").toString());
        options.set(StaticOptions.REPOPATH, home.resolve("repo").toString());
        context = new Context(options);
        session = new LocalSession(context);
        try {
            if (!options.dbExists(BASE)) {
                persist("db:create", initial);
            }
        } catch (IOException | RuntimeException error) {
            close();
            throw error;
        }
    }

    byte[] read() throws IOException {
        return Xml.utf8(session.execute(new XQuery("db:get('%s', '%s')".formatted(BASE, DOCUMENT))));
    }

    void write(byte[] document) throws IOException {
        persist("db:put", document);
    }

    private void persist(String operation, byte[] document) throws IOException {
        try (var query = session.query("""
                declare variable $xml external;
                %s('%s', parse-xml($xml), '%s')
                """.formatted(operation, BASE, DOCUMENT))) {
            query.bind("xml", new String(document, StandardCharsets.UTF_8));
            query.execute();
        }
    }

    @Override
    public void close() {
        session.close();
        context.close();
    }
}
