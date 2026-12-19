package com.carenest.service.child.impl;

import java.net.URI;
import java.util.*;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

// Đọc quan hệ nội bộ của XLSX để giữ đúng ô neo, kể cả khi Excel dùng lại một tệp ảnh.
final class EnrollmentWorkbookPictures {
    private static final String REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private final Map<String, byte[]> parts;
    private final Map<String, Document> documents = new HashMap<>();
    private final Map<String, Map<String, Element>> relations = new HashMap<>();
    private final Map<Integer, Map<Integer, List<byte[]>>> pictures = new HashMap<>();
    private final Map<Integer, byte[]> richImages = new HashMap<>();
    private long expandedBytes;

    EnrollmentWorkbookPictures(Map<String, byte[]> parts, String sheet, Document worksheet) throws Exception {
        this.parts = parts;
        for (Element link : elements(worksheet.getDocumentElement(), "drawing")) {
            String drawing = related(sheet, link.getAttributeNS(REL, "id"));
            for (Element pic : elements(document(drawing), "pic")) {
                Element anchor = (Element) pic.getParentNode();
                Element from = first(anchor, "from");
                int row = Integer.parseInt(first(from, "row").getTextContent()) + 1;
                int col = Integer.parseInt(first(from, "col").getTextContent());
                Element blip = first(pic, "blip");
                add(row, col, image(drawing, blip.getAttributeNS(REL, "embed")));
            }
        }
    }

    Set<Integer> rows() {
        return pictures.keySet();
    }

    Map<Integer, List<byte[]>> at(int row) {
        return pictures.getOrDefault(row, Map.of());
    }

    private void add(int row, int column, byte[] bytes) {
        // Ảnh ở dòng tiêu đề (logo trang trí) không thuộc trẻ nào nên bỏ qua.
        if (row == 1) return;
        if (row < 2 || column < 0 || column >= 128) throw new IllegalArgumentException();
        expandedBytes += bytes.length;
        if (expandedBytes > 32L * 1024 * 1024) throw new IllegalArgumentException();
        pictures.computeIfAbsent(row, unused -> new HashMap<>())
                .computeIfAbsent(column, unused -> new ArrayList<>())
                .add(bytes);
    }

    boolean inCell(int row, int col, Element cell) throws Exception {
        int vm = Integer.parseInt(cell.getAttribute("vm"));
        byte[] bytes = richImages.get(vm);
        if (bytes == null) {
            bytes = richImage(vm);
            if (bytes == null) return false;
            richImages.put(vm, bytes);
        }
        add(row, col, bytes);
        return true;
    }

    private byte[] richImage(int vm) throws Exception {
        Element metadata = document(workbookPart("sheetMetadata"));
        Element block = elements(first(metadata, "valueMetadata"), "bk").get(vm - 1);
        for (Element rc : elements(block, "rc")) {
            int type = Integer.parseInt(rc.getAttribute("t")) - 1;
            if (!"XLRICHVALUE"
                    .equals(elements(metadata, "metadataType").get(type).getAttribute("name"))) continue;
            Element future = elements(metadata, "futureMetadata").stream()
                    .filter(e -> "XLRICHVALUE".equals(e.getAttribute("name")))
                    .findFirst()
                    .orElseThrow();
            Element record = elements(future, "bk").get(Integer.parseInt(rc.getAttribute("v")));
            int valueIndex = Integer.parseInt(first(record, "rvb").getAttribute("i"));
            Element value =
                    elements(document(workbookPart("rdRichValue")), "rv").get(valueIndex);
            int structureIndex = Integer.parseInt(value.getAttribute("s"));
            Element structure = elements(document(workbookPart("rdRichValueStructure")), "s")
                    .get(structureIndex);
            var keys = elements(structure, "k");
            for (int i = 0; i < keys.size(); i++) {
                if (!"_rvRel:LocalImageIdentifier".equals(keys.get(i).getAttribute("n"))) continue;
                int index = Integer.parseInt(elements(value, "v").get(i).getTextContent());
                String links = workbookPart("richValueRel");
                String id = elements(document(links), "rel").get(index).getAttributeNS(REL, "id");
                return image(links, id);
            }
        }
        return null;
    }

    private byte[] image(String owner, String id) throws Exception {
        if (id.isEmpty()) return new byte[0];
        String path = related(owner, id);
        return parts.getOrDefault(path, new byte[0]);
    }

    private String workbookPart(String type) throws Exception {
        String owner = "xl/workbook.xml";
        for (Element rel : relationships(owner).values()) {
            String uri = rel.getAttribute("Type");
            if (uri.substring(uri.lastIndexOf('/') + 1).equalsIgnoreCase(type)) return target(owner, rel);
        }
        throw new IllegalArgumentException();
    }

    private String related(String owner, String id) throws Exception {
        Element rel = relationships(owner).get(id);
        if (rel == null) throw new IllegalArgumentException();
        return target(owner, rel);
    }

    private static String target(String owner, Element rel) {
        if ("External".equals(rel.getAttribute("TargetMode"))) return "";
        URI path = URI.create("/" + owner).resolve(rel.getAttribute("Target")).normalize();
        if (path.isAbsolute() || path.getAuthority() != null || !path.getPath().startsWith("/xl/"))
            throw new IllegalArgumentException();
        return path.getPath().substring(1);
    }

    private Map<String, Element> relationships(String owner) throws Exception {
        var cached = relations.get(owner);
        if (cached != null) return cached;
        int slash = owner.lastIndexOf('/') + 1;
        var doc = document(owner.substring(0, slash) + "_rels/" + owner.substring(slash) + ".rels");
        Map<String, Element> byId = new HashMap<>();
        for (Element rel : elements(doc, "Relationship")) byId.put(rel.getAttribute("Id"), rel);
        relations.put(owner, byId);
        return byId;
    }

    private Element document(String name) throws Exception {
        Document doc = documents.get(name);
        if (doc == null) {
            doc = EnrollmentTableReader.xml(parts.get(name));
            documents.put(name, doc);
        }
        return doc.getDocumentElement();
    }

    private static Element first(Element parent, String name) {
        return elements(parent, name).getFirst();
    }

    private static List<Element> elements(Element parent, String name) {
        NodeList nodes = parent.getElementsByTagNameNS("*", name);
        List<Element> list = new ArrayList<>(nodes.getLength());
        for (int i = 0; i < nodes.getLength(); i++) list.add((Element) nodes.item(i));
        return list;
    }
}
