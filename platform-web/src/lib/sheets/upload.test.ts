import { describe, expect, it } from "vitest";
import type { ImportReport } from "./api";
import {
  changedOnTheWay,
  hasWorksheetChoice,
  kindOfFile,
  leftOut,
  limitWords,
  placesWords,
  refusalBeforeSending,
  chartLines,
  embeddedGroups,
  placeCount,
  reportSummary,
  severalTabs,
  tabName,
  tabWords,
  unplacedGroups,
  worksheetWords,
} from "./upload";

const REPORT: ImportReport = {
  columns: 12,
  rows: 80,
  mergedAreas: 3,
  notes: [
    { code: "images", count: 2, leftOut: true, words: "2 images were left out." },
    { code: "dates", count: 4, leftOut: false, words: "4 dates were written year-month-day." },
  ],
};

describe("the kind of file", () => {
  it("is read from the extension, in any case", () => {
    expect(kindOfFile("Checks.XLSX")).toBe("xlsx");
    expect(kindOfFile("list.csv")).toBe("csv");
    expect(kindOfFile(" list.csv ")).toBe("csv");
  });

  it("is nothing for a file the screen does not offer to read", () => {
    for (const name of ["old.xls", "macros.xlsm", "sheet.ods", "notes.txt", "xlsx", ""]) {
      expect(kindOfFile(name)).toBeNull();
    }
  });
});

describe("the limit in words", () => {
  it("uses megabytes, kilobytes and bytes", () => {
    expect(limitWords(5_000_000)).toBe("5 MB");
    expect(limitWords(2_500_000)).toBe("2.5 MB");
    expect(limitWords(64_000)).toBe("64 KB");
    expect(limitWords(900)).toBe("900 bytes");
  });
});

describe("what spares a long upload", () => {
  it("refuses a kind that is not offered, an empty file and one over the size the API states", () => {
    expect(refusalBeforeSending({ name: "a.ods", size: 10 }, 1000)).toMatch(/\.xlsx.*\.csv/);
    expect(refusalBeforeSending({ name: "a.csv", size: 0 }, 1000)).toBe("The file is empty.");
    expect(refusalBeforeSending({ name: "a.csv", size: 1001 }, 1000)).toBe("The file is larger than the allowed 1 KB.");
  });

  it("lets a good file through, and any size when the API stated none", () => {
    expect(refusalBeforeSending({ name: "a.csv", size: 1000 }, 1000)).toBeNull();
    expect(refusalBeforeSending({ name: "a.xlsx", size: 99_999_999 }, undefined)).toBeNull();
  });
});

describe("the words for what a file gives", () => {
  it("says the columns, the rows and the merged areas", () => {
    expect(reportSummary(REPORT)).toBe("12 columns, 80 rows, 3 merged areas");
    expect(reportSummary({ columns: 1, rows: 1, mergedAreas: 0, notes: [] })).toBe("1 column, 1 row");
    expect(reportSummary({ columns: 4, rows: 0, mergedAreas: 1, notes: [] })).toBe(
      "4 columns, no named rows, 1 merged area",
    );
  });

  it("separates what was left out from what came in another form", () => {
    expect(leftOut(REPORT).map((note) => note.code)).toEqual(["images"]);
    expect(changedOnTheWay(REPORT).map((note) => note.code)).toEqual(["dates"]);
  });

  it("shows the kept blank cells and the title row with what came in, never with what was left out", () => {
    const report: ImportReport = {
      ...REPORT,
      firstRowLabels: false,
      firstRowIsTitle: true,
      notes: [
        { code: "bordered_blanks", count: 19, leftOut: false, words: "19 blank cells with a border were kept as cells to be filled in." },
        { code: "title_row", count: 1, leftOut: false, words: "1 title row was found." },
        { code: "images", count: 1, leftOut: true, words: "1 image was left out." },
      ],
    };

    expect(changedOnTheWay(report).map((note) => note.code)).toEqual(["bordered_blanks", "title_row"]);
    expect(leftOut(report).map((note) => note.code)).toEqual(["images"]);
    expect(reportSummary(report)).toBe("12 columns, 80 rows, 3 merged areas");
  });
});

describe("the choice of a worksheet", () => {
  it("is offered only when the workbook has more than one visible worksheet", () => {
    expect(hasWorksheetChoice(REPORT)).toBe(false);
    expect(hasWorksheetChoice({ ...REPORT, worksheets: [{ index: 0, title: "A", rows: 1, columns: 1 }] })).toBe(false);
    expect(
      hasWorksheetChoice({
        ...REPORT,
        worksheets: [
          { index: 0, title: "A", rows: 1, columns: 1 },
          { index: 1, title: "B", rows: 1, columns: 1 },
        ],
      }),
    ).toBe(true);
  });

  it("names a worksheet by its title and the size the file says, or by its number when it has no usable title", () => {
    expect(worksheetWords({ index: 1, title: "Data", rows: 60, columns: 22 })).toBe("Data (about 60 rows, 22 columns)");
    expect(worksheetWords({ index: 1, rows: 1, columns: 1 })).toBe("Worksheet 2 (about 1 row, 1 column)");
    expect(worksheetWords({ index: 0, title: "Empty", rows: 0, columns: 0 })).toBe("Empty");
  });

  it("writes the cells where embedded files stood as a person reads them in the program", () => {
    expect(
      placesWords([
        { row: 12, column: "B" },
        { row: 14, column: "AA" },
      ]),
    ).toBe("B12, AA14");
  });

  it("gives the sheet's address beside the file's when rows above the table did not become rows of the sheet (SH5.1)", () => {
    expect(
      placesWords([
        { row: 12, column: "B", sheetRow: 10 },
        { row: 5, column: "C", sheetRow: 5 },
        { row: 1, column: "D", sheetRow: undefined },
      ]),
    ).toBe("B12 in the file (B10 on the sheet), C5, D1");
  });
});

// SH7: a workbook gives one sheet for each worksheet that came in.
describe("what a workbook of several worksheets gives", () => {
  const tab = (key: string, title: string | undefined, worksheet: number, dimension: number, places = {}) => ({
    key,
    title,
    worksheet,
    dimension,
    columns: 4,
    rows: dimension === 1 ? 0 : 12,
    mergedAreas: 0,
    firstRowLabels: true,
    firstRowIsTitle: false,
    embeddedFilePlaces: [],
    unplacedBoxPlaces: [],
    chartsLeftOut: 0,
    ...places,
  });
  const CHECKLIST = tab("main", "Checklist", 0, 2, { embeddedFilePlaces: [{ row: 5, column: "B" }] });
  const UNTITLED = tab("t2", undefined, 1, 1, { unplacedBoxPlaces: [{ row: 9, column: "C", sheetRow: 9 }] });
  const TWO: ImportReport = { columns: 8, rows: 12, mergedAreas: 0, notes: [], tabs: [CHECKLIST, UNTITLED] };

  it("says there are several sheets only when the file made more than one", () => {
    expect(severalTabs(TWO)).toBe(true);
    expect(severalTabs({ ...TWO, tabs: [CHECKLIST] })).toBe(false);
    expect(severalTabs({ columns: 1, rows: 1, mergedAreas: 0, notes: [] })).toBe(false);
  });

  it("puts the number of sheets before the totals", () => {
    expect(reportSummary(TWO)).toBe("2 sheets: 8 columns, 12 rows");
    expect(reportSummary({ ...TWO, tabs: [CHECKLIST] })).toBe("8 columns, 12 rows");
  });

  it("names a tab by its worksheet, or by its place when the worksheet's name cannot be a title", () => {
    expect(tabName(CHECKLIST)).toBe("Checklist");
    expect(tabName(UNTITLED)).toBe("Worksheet 2");
  });

  it("says in a line what a tab gives, and that the filler adds the rows when that is how it was made", () => {
    expect(tabWords(CHECKLIST)).toBe("Checklist: 4 columns, 12 rows");
    expect(tabWords(UNTITLED)).toBe("Worksheet 2: 4 columns, the person who fills it in adds the rows");
  });

  it("groups the places that could not be placed by the sheet they belong to", () => {
    expect(embeddedGroups(TWO)).toEqual([{ name: "Checklist", places: [{ row: 5, column: "B" }] }]);
    expect(unplacedGroups(TWO)).toEqual([{ name: "Worksheet 2", places: [{ row: 9, column: "C", sheetRow: 9 }] }]);
    expect(placeCount(embeddedGroups(TWO)) + placeCount(unplacedGroups(TWO))).toBe(2);
  });

  it("says where the charts that were not brought in stood, by the position of the tab and never by its name", () => {
    const charted: ImportReport = {
      ...TWO,
      tabs: [{ ...CHECKLIST, chartsLeftOut: 1 }, UNTITLED, { ...UNTITLED, key: "t3", chartsLeftOut: 120 }],
    };

    expect(chartLines(charted)).toEqual(["1 chart on tab 1 was not imported.", "120 charts on tab 3 were not imported."]);
    expect(chartLines(TWO)).toEqual([]);
  });

  it("says nothing by tab for a file that made one sheet, or for an older server that sends no count", () => {
    expect(chartLines({ ...TWO, tabs: [{ ...CHECKLIST, chartsLeftOut: 4 }] })).toEqual([]);
    const older = { ...UNTITLED } as Partial<typeof UNTITLED>;
    delete older.chartsLeftOut;
    expect(chartLines({ ...TWO, tabs: [CHECKLIST, older as typeof UNTITLED] })).toEqual([]);
  });

  it("groups the places of a file that made one sheet without a name, and reads an older server that sends no tabs", () => {
    const one: ImportReport = { columns: 1, rows: 1, mergedAreas: 0, notes: [], embeddedFilePlaces: [{ row: 2, column: "A" }] };

    expect(embeddedGroups(one)).toEqual([{ name: null, places: [{ row: 2, column: "A" }] }]);
    expect(unplacedGroups(one)).toEqual([]);
  });
});
