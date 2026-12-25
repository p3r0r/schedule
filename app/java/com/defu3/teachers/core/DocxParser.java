package com.defu3.teachers.core;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

// Достаю текст из DOCX средствами JDK (это zip с xml внутри), без сторонних библиотек.
// Табличная вёрстка у колледжа бывает разная, поэтому готовлю несколько представлений
// таблицы, а дальше PdfParser выберет то, из которого распозналось больше групп.

final class DocxParser {
    private static final String WORD_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final int MAX_XML_BYTES = 8 * 1024 * 1024; // защита от zip-бомбы

    private DocxParser() { }

    // Несколько вариантов текста одного документа.
    static List<String> candidates(byte[] bytes) {
        Document doc = parseXml(readDocumentXml(bytes));
        NodeList bodyNodes = doc.getElementsByTagNameNS(WORD_NS, "body");
        if (bodyNodes.getLength() == 0) throw new IllegalArgumentException("В DOCX нет основного содержимого");
        Element body = (Element) bodyNodes.item(0);

        String rows = collect(body, Layout.ROW_CELLS);
        String columns = collect(body, Layout.COLUMN_CELLS);
        String joined = collect(body, Layout.ROW_JOINED);

        List<String> out = new ArrayList<String>();
        out.add(normalize(rows, false));
        if (!columns.equals(rows)) out.add(normalize(columns, false));
        if (!joined.equals(rows) && !joined.equals(columns)) out.add(normalize(joined, true));
        return out;
    }

    // Строки всех таблиц документа: каждая строка — массив ячеек, пустые сохраняются,
    // чтобы колонки «Группа | № пары | Дисциплина | Преподаватель | Кабинет» не съезжали.
    static List<String[]> tableRows(byte[] bytes) {
        Document doc = parseXml(readDocumentXml(bytes));
        NodeList bodyNodes = doc.getElementsByTagNameNS(WORD_NS, "body");
        if (bodyNodes.getLength() == 0) throw new IllegalArgumentException("В DOCX нет основного содержимого");
        Element body = (Element) bodyNodes.item(0);
        List<String[]> rows = new ArrayList<String[]>();
        collectTableRows(body, rows);
        return rows;
    }

    private static void collectTableRows(Element parent, List<String[]> out) {
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element)) continue;
            Element element = (Element) child;
            if ("tbl".equals(element.getLocalName())) {
                for (Element row : directChildren(element, "tr")) {
                    List<Element> cells = directChildren(row, "tc");
                    String[] values = new String[cells.size()];
                    for (int i = 0; i < values.length; i++) values[i] = cellText(cells.get(i));
                    out.add(values);
                }
            } else {
                collectTableRows(element, out);
            }
        }
    }

    private static byte[] readDocumentXml(byte[] bytes) {
        try {
            ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes));
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!"word/document.xml".equals(entry.getName())) continue;
                ByteArrayOutputStream out = new ByteArrayOutputStream(128 * 1024);
                byte[] buf = new byte[8192];
                int n;
                while ((n = zip.read(buf)) != -1) {
                    if (out.size() + n > MAX_XML_BYTES) {
                        throw new IllegalArgumentException("DOCX слишком большой после распаковки");
                    }
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
            throw new IllegalArgumentException("В файле нет word/document.xml — это не обычный DOCX");
        } catch (IOException e) {
            throw new IllegalArgumentException("Не удалось прочитать DOCX", e);
        }
    }

    private static Document parseXml(byte[] xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            // На Android часть этих проверок не поддерживается и бросает исключение.
            // Ставлю каждую отдельно: не поддержали — не страшно, главное не падать.
            setFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true);
            setFeature(factory, "http://xml.org/sax/features/external-general-entities", false);
            setFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false);
            setFeature(factory, XMLConstants.FEATURE_SECURE_PROCESSING, true);
            try { factory.setXIncludeAware(false); } catch (Exception ignored) { }
            try { factory.setExpandEntityReferences(false); } catch (Exception ignored) { }
            return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        } catch (Exception e) {
            throw new IllegalArgumentException("Не удалось разобрать XML внутри DOCX", e);
        }
    }

    private static void setFeature(DocumentBuilderFactory factory, String name, boolean value) {
        try {
            factory.setFeature(name, value);
        } catch (Exception ignored) {
            // на Android этой настройки может не быть — пропускаем
        }
    }

    private enum Layout { ROW_CELLS, COLUMN_CELLS, ROW_JOINED }

    private static String collect(Element body, Layout layout) {
        StringBuilder out = new StringBuilder();
        appendBlocks(body, out, layout);
        return out.toString();
    }

    // Прохожу по абзацам, таблицам и вложенным блокам.
    private static void appendBlocks(Element parent, StringBuilder out, Layout layout) {
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element)) continue;
            Element element = (Element) child;
            String local = element.getLocalName();
            if ("p".equals(local)) appendParagraph(element, out);
            else if ("tbl".equals(local)) appendTable(element, out, layout);
            else appendBlocks(element, out, layout);
        }
    }

    private static void appendTable(Element table, StringBuilder out, Layout layout) {
        List<Element> rows = directChildren(table, "tr");
        if (layout == Layout.ROW_JOINED) {
            for (Element row : rows) {
                List<String> cells = new ArrayList<String>();
                for (Element cell : directChildren(row, "tc")) {
                    String value = cellText(cell);
                    if (!value.trim().isEmpty()) cells.add(value);
                }
                if (!cells.isEmpty()) out.append(join(cells, " ")).append('\n');
            }
            return;
        }

        if (layout == Layout.ROW_CELLS) {
            for (Element row : rows) {
                for (Element cell : directChildren(row, "tc")) appendCell(cell, out);
            }
            return;
        }

        // Колонками: сначала все первые ячейки строк, потом вторые и т.д.
        int maxColumns = 0;
        List<List<Element>> rowCells = new ArrayList<List<Element>>();
        for (Element row : rows) {
            List<Element> cells = directChildren(row, "tc");
            rowCells.add(cells);
            if (cells.size() > maxColumns) maxColumns = cells.size();
        }
        for (int column = 0; column < maxColumns; column++) {
            for (List<Element> cells : rowCells) {
                if (column < cells.size()) appendCell(cells.get(column), out);
            }
        }
    }

    private static String cellText(Element cell) {
        List<String> paragraphs = new ArrayList<String>();
        for (Element p : descendantParagraphs(cell)) {
            String text = paragraphText(p);
            if (!text.trim().isEmpty()) paragraphs.add(text);
        }
        return join(paragraphs, " ");
    }

    private static void appendCell(Element cell, StringBuilder out) {
        for (Element p : descendantParagraphs(cell)) appendParagraph(p, out);
    }

    private static List<Element> directChildren(Element parent, String localName) {
        List<Element> result = new ArrayList<Element>();
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element && localName.equals(((Element) child).getLocalName())) {
                result.add((Element) child);
            }
        }
        return result;
    }

    private static List<Element> descendantParagraphs(Element parent) {
        List<Element> result = new ArrayList<Element>();
        collectParagraphs(parent, result, true);
        return result;
    }

    private static void collectParagraphs(Element parent, List<Element> result, boolean root) {
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (!(child instanceof Element)) continue;
            Element element = (Element) child;
            String local = element.getLocalName();
            if ("p".equals(local)) {
                result.add(element);
            } else if ("tbl".equals(local) && !root) {
                continue; // вложенная таблица обрабатывается отдельно, не дублирую
            } else {
                collectParagraphs(element, result, false);
            }
        }
    }

    private static void appendParagraph(Element paragraph, StringBuilder out) {
        String line = paragraphText(paragraph);
        if (!line.isEmpty()) out.append(line).append('\n');
    }

    private static String paragraphText(Element paragraph) {
        StringBuilder text = new StringBuilder();
        appendInline(paragraph, text);
        return text.toString().replace('\u00A0', ' ').replaceAll("[ \\t]+", " ").trim();
    }

    private static void appendInline(Node node, StringBuilder out) {
        if (node instanceof Element) {
            String local = ((Element) node).getLocalName();
            if ("t".equals(local)) {
                out.append(((Element) node).getTextContent());
                return;
            }
            if ("tab".equals(local) || "br".equals(local) || "cr".equals(local)) {
                out.append(' ');
                return;
            }
        }
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
            appendInline(child, out);
        }
    }

    private static String normalize(String text, boolean joinedRows) {
        StringBuilder result = new StringBuilder();
        for (String raw : text.split("\\r\\n|\\r|\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            // у некоторых шаблонов перед группой стоит подпись "Группа:"
            line = line.replaceFirst("(?iu)^группа\\s*(?:№\\s*)?[:：-]\\s*", "");
            line = line.replace('\u00A0', ' ').replaceAll("[ \\t]+", " ").trim();
            if (joinedRows) {
                // номер пары иногда лежит в отдельной ячейке без точки — доставляю точку
                line = line.replaceFirst(
                        "(?iu)^((?:(?:КСК|ОП|ИС)[\\s-]*\\d+(?:\\.\\d+)?)|(?:[1-9]\\d{1,2}(?:\\.\\d+)?))\\s+([1-9])\\s+(.+)$",
                        "$1 $2. $3");
                line = line.replaceFirst("(?iu)^([1-9])\\s*пара\\s+(.+)$", "$1. $2");
                line = line.replaceFirst("^([1-9])\\s+(.+)$", "$1. $2");
            }
            if (!line.isEmpty()) result.append(line).append('\n');
        }
        return result.toString();
    }

    private static String join(List<String> values, String separator) {
        StringBuilder sb = new StringBuilder();
        for (String value : values) {
            if (sb.length() > 0) sb.append(separator);
            sb.append(value);
        }
        return sb.toString();
    }
}
