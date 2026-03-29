package com.researchagent.retrieval;

import com.researchagent.retrieval.model.OpenAlexField;
import java.util.List;

public final class OpenAlexFieldCatalog {

    private static final List<OpenAlexField> FIELDS = List.of(
            new OpenAlexField(11, "Agricultural and Biological Sciences", "Life Sciences"),
            new OpenAlexField(12, "Arts and Humanities", "Social Sciences"),
            new OpenAlexField(13, "Biochemistry, Genetics and Molecular Biology", "Life Sciences"),
            new OpenAlexField(14, "Business, Management and Accounting", "Social Sciences"),
            new OpenAlexField(15, "Chemical Engineering", "Physical Sciences"),
            new OpenAlexField(16, "Chemistry", "Physical Sciences"),
            new OpenAlexField(17, "Computer Science", "Physical Sciences"),
            new OpenAlexField(18, "Decision Sciences", "Social Sciences"),
            new OpenAlexField(19, "Earth and Planetary Sciences", "Physical Sciences"),
            new OpenAlexField(20, "Economics, Econometrics and Finance", "Social Sciences"),
            new OpenAlexField(21, "Energy", "Physical Sciences"),
            new OpenAlexField(22, "Engineering", "Physical Sciences"),
            new OpenAlexField(23, "Environmental Science", "Physical Sciences"),
            new OpenAlexField(24, "Immunology and Microbiology", "Life Sciences"),
            new OpenAlexField(25, "Materials Science", "Physical Sciences"),
            new OpenAlexField(26, "Mathematics", "Physical Sciences"),
            new OpenAlexField(27, "Medicine", "Health Sciences"),
            new OpenAlexField(28, "Neuroscience", "Life Sciences"),
            new OpenAlexField(29, "Nursing", "Health Sciences"),
            new OpenAlexField(30, "Pharmacology, Toxicology and Pharmaceutics", "Life Sciences"),
            new OpenAlexField(31, "Physics and Astronomy", "Physical Sciences"),
            new OpenAlexField(32, "Psychology", "Social Sciences"),
            new OpenAlexField(33, "Social Sciences", "Social Sciences"),
            new OpenAlexField(34, "Veterinary", "Health Sciences"),
            new OpenAlexField(35, "Dentistry", "Health Sciences"),
            new OpenAlexField(36, "Health Professions", "Health Sciences"));

    private OpenAlexFieldCatalog() {
    }

    public static List<OpenAlexField> fields() {
        return FIELDS;
    }
}

