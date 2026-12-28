package com.sealease.backend.withdrawal.service;

import com.sealease.backend.common.exception.BusinessException;
import com.sealease.backend.common.exception.ErrorCode;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.CellType;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The Excel (.xlsx) sheet of a bank withdrawal batch, which finance pays from the bank: one row per withdrawal with the
 * investor's account and the amount, as each is paid by its own transfer with its own bank reference. Finance fills in
 * Status, UTR and Remarks and uploads it back to record the whole batch. Cash at the office has no sheet.
 */
final class WithdrawalSheet {

	static final String CONTENT_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

	static final String WITHDRAWAL_ID = "Withdrawal ID";
	static final String ACCOUNT_NUMBER = "Account Number";
	static final String AMOUNT = "Amount";
	static final String STATUS = "Status";
	static final String UTR = "UTR";
	static final String REMARKS = "Remarks";
	static final List<String> HEADER = List.of("Serial No", WITHDRAWAL_ID, "User Code", "Name", ACCOUNT_NUMBER,
			"IFSC Code", AMOUNT, STATUS, UTR, REMARKS);
	private static final double[] WIDTHS = { 10, 16, 12, 30, 22, 14, 14, 12, 26, 40 };
	private static final int ZIP_HEADER = 4;
	/** Excel keeps only this many digits of a number: anything longer must be text. */
	private static final int NUMBER_DIGITS = 15;

	/** One withdrawal's row: which one, who, which account, how much. */
	record Line(String reference, String userCode, String name, String accountNumber, String ifsc, BigDecimal amount) {
	}

	/**
	 * One row read back: its row number as Excel shows it, its cells by {@link #key column}, and which of those are
	 * numbers too long for Excel to keep exactly.
	 */
	record Entry(int row, Map<String, String> cells, Set<String> rounded) {

		String get(String column) {
			return cells.getOrDefault(key(column), "");
		}

		boolean mayBeRounded(String column) {
			return rounded.contains(key(column));
		}

		/** Never the cells: they hold full account numbers. */
		@Override
		public String toString() {
			return "Entry[row=" + row + "]";
		}

	}

	private WithdrawalSheet() {
	}

	static byte[] write(List<Line> lines) {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (Workbook workbook = new Workbook(out, "SeaLease", "1.0")) {
			Worksheet sheet = workbook.newWorksheet("Withdrawals");
			for (int c = 0; c < HEADER.size(); c++) {
				sheet.value(0, c, HEADER.get(c));
				sheet.width(c, WIDTHS[c]);
			}
			sheet.range(0, 0, 0, HEADER.size() - 1).style().bold().fillColor("E8E2D4").set();
			for (int i = 0; i < lines.size(); i++) {
				Line line = lines.get(i);
				int r = i + 1;
				int c = 0;
				sheet.value(r, c++, r);
				sheet.value(r, c++, line.reference());
				sheet.value(r, c++, line.userCode());
				sheet.value(r, c++, line.name());
				// Text, so leading zeros survive.
				sheet.value(r, c++, line.accountNumber());
				sheet.value(r, c++, line.ifsc());
				sheet.value(r, c, line.amount());
				sheet.style(r, c).format("#,##0.00").set();
				// Text too, or Excel would round a long reference typed here.
				sheet.style(r, HEADER.indexOf(UTR)).format("@").set();
			}
			sheet.freezePane(0, 1);
			workbook.finish();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	/** The rows of a sheet uploaded back, without blank ones; refused when it is not the sheet or has over {@code maxRows}. */
	static List<Entry> read(byte[] content, int maxRows) {
		if (content.length < ZIP_HEADER || !ReadableWorkbook.isOOXMLZipHeader(content)) {
			throw refused("Upload the bank sheet as an Excel (.xlsx) file");
		}
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(content));
				Stream<Row> rows = workbook.getFirstSheet().openStream()) {
			Map<Integer, String> columns = null;
			List<Entry> entries = new ArrayList<>();
			for (Row row : (Iterable<Row>) rows::iterator) {
				if (columns == null) {
					columns = columns(row);
					continue;
				}
				Map<String, String> cells = new HashMap<>();
				Set<String> rounded = new HashSet<>();
				columns.forEach((c, name) -> {
					String text = text(row, c);
					cells.put(name, text);
					if (text.length() > NUMBER_DIGITS && row.getCell(c).getType() == CellType.NUMBER) {
						rounded.add(name);
					}
				});
				if (cells.values().stream().allMatch(String::isEmpty)) {
					continue;
				}
				if (entries.size() == maxRows) {
					throw refused("The sheet has more rows than the batch has withdrawals: upload the sheet of this batch");
				}
				entries.add(new Entry(row.getRowNum(), cells, rounded));
			}
			if (entries.isEmpty()) {
				throw refused("The sheet has no withdrawals in it");
			}
			return entries;
		}
		catch (BusinessException e) {
			throw e;
		}
		catch (IOException | RuntimeException e) {
			// A damaged workbook fails in whichever part of it is damaged.
			throw refused("The file could not be read as an Excel workbook");
		}
	}

	private static Map<Integer, String> columns(Row header) {
		Map<Integer, String> columns = new HashMap<>();
		for (int c = 0; c < header.getCellCount(); c++) {
			String name = key(text(header, c));
			if (!name.isEmpty() && !columns.containsValue(name)) {
				columns.put(c, name);
			}
		}
		for (String required : List.of(WITHDRAWAL_ID, ACCOUNT_NUMBER, AMOUNT, STATUS, UTR, REMARKS)) {
			if (!columns.containsValue(key(required))) {
				throw refused("The sheet has no \"" + required + "\" column: download the bank sheet again and fill that one in");
			}
		}
		return columns;
	}

	/** Column names match whatever their case and spacing. */
	private static String key(String column) {
		return column.toLowerCase(Locale.ROOT).replaceAll("[\\s_.-]", "");
	}

	private static BusinessException refused(String message) {
		return new BusinessException(ErrorCode.VALIDATION_FAILED, message);
	}

	private static String text(Row row, int column) {
		Cell cell = column < row.getCellCount() ? row.getCell(column) : null;
		if (cell == null) {
			return "";
		}
		if (cell.getType() == CellType.NUMBER) {
			// Never "1.23E+11", which is how a long number may be stored.
			return cell.asNumber().stripTrailingZeros().toPlainString();
		}
		String text = cell.getText();
		return text == null ? "" : text.strip();
	}

}
