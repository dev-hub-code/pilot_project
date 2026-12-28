package com.sealease.backend.withdrawal.service;

import com.sealease.backend.common.exception.BusinessException;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.dhatim.fastexcel.reader.CellType;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WithdrawalSheetTest {

	@Test
	void writesOneRowPerWithdrawalWithTheColumnsFinanceFillsIn() throws Exception {
		byte[] file = WithdrawalSheet.write(List.of(
				new WithdrawalSheet.Line("WD-100001", "SL03500", "Asha Rao", "000123456789", "HDFC0001234", new BigDecimal("1200.50")),
				new WithdrawalSheet.Line("WD-100002", "SL03501", "Ravi Kumar", "987654321012", "SBIN0000001", new BigDecimal("75.00"))));

		List<List<String>> rows = rows(file);
		assertThat(rows).hasSize(3);
		assertThat(rows.getFirst())
			.containsExactly("Serial No", "Withdrawal ID", "User Code", "Name", "Account Number", "IFSC Code", "Amount",
					"Status", "UTR", "Remarks");
		// Account numbers are text: leading zeros survive.
		assertThat(rows.get(1).subList(0, 6)).containsExactly("1", "WD-100001", "SL03500", "Asha Rao", "000123456789",
				"HDFC0001234");
		assertThat(new BigDecimal(rows.get(1).get(6))).isEqualByComparingTo("1200.50");
		assertThat(rows.get(2).get(1)).isEqualTo("WD-100002");
	}

	@Test
	void textThatLooksLikeAFormulaStaysText() throws Exception {
		byte[] file = WithdrawalSheet.write(List.of(
				new WithdrawalSheet.Line("WD-100001", "SL03500", "=HYPERLINK(\"http://x\")", "+123", "@cmd", BigDecimal.ONE)));
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(file))) {
			Row row = workbook.getFirstSheet().read().get(1);
			for (int c = 3; c <= 5; c++) {
				assertThat(row.getCell(c).getType()).isEqualTo(CellType.STRING);
			}
			assertThat(row.getCellText(3)).isEqualTo("=HYPERLINK(\"http://x\")");
		}
	}

	@Test
	void readsBackWhatItWroteWithLeadingZeros() {
		List<WithdrawalSheet.Entry> entries = WithdrawalSheet.read(WithdrawalSheet.write(List.of(
				new WithdrawalSheet.Line("WD-100001", "SL03500", "Asha Rao", "000123456789", "HDFC0001234",
						new BigDecimal("1200.50")))), 10);
		assertThat(entries).hasSize(1);
		WithdrawalSheet.Entry entry = entries.getFirst();
		assertThat(entry.row()).isEqualTo(2);
		assertThat(entry.get("Withdrawal ID")).isEqualTo("WD-100001");
		assertThat(entry.get("account_number")).isEqualTo("000123456789");
		assertThat(new BigDecimal(entry.get("Amount"))).isEqualByComparingTo("1200.50");
		assertThat(entry.get("Status")).isEmpty();
		assertThat(entry.get("UTR")).isEmpty();
		assertThat(entry.toString()).doesNotContain("123456789");
	}

	@Test
	void aLongReferenceKeptAsANumberIsFlaggedButTextIsNot() throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (Workbook workbook = new Workbook(out, "test", "1.0")) {
			Worksheet sheet = workbook.newWorksheet("Sheet1");
			for (int c = 0; c < WithdrawalSheet.HEADER.size(); c++) {
				sheet.value(0, c, WithdrawalSheet.HEADER.get(c));
			}
			int utr = WithdrawalSheet.HEADER.indexOf("UTR");
			sheet.value(1, utr, new BigDecimal("1234567890123450000"));
			sheet.value(2, utr, "1234567890123450000");
			sheet.value(3, utr, new BigDecimal("628012345678"));
		}
		List<WithdrawalSheet.Entry> entries = WithdrawalSheet.read(out.toByteArray(), 10);
		assertThat(entries).extracting(e -> e.mayBeRounded("UTR")).containsExactly(true, false, false);
		assertThat(entries.get(2).get("UTR")).isEqualTo("628012345678");
	}

	@Test
	void whatIsNotTheSheetIsRefused() {
		byte[] sheet = WithdrawalSheet.write(List.of(
				new WithdrawalSheet.Line("WD-1", "SL1", "A", "1", "I", BigDecimal.ONE),
				new WithdrawalSheet.Line("WD-2", "SL2", "B", "2", "I", BigDecimal.ONE)));
		assertThatThrownBy(() -> WithdrawalSheet.read(sheet, 1)).hasMessageContaining("more rows");
		assertThatThrownBy(() -> WithdrawalSheet.read(WithdrawalSheet.write(List.of()), 1)).hasMessageContaining("no withdrawals");
		assertThatThrownBy(() -> WithdrawalSheet.read("a,b".getBytes(), 1)).hasMessageContaining(".xlsx");
		for (int kept : new int[] { 60, sheet.length / 2, sheet.length - 30 }) {
			byte[] broken = Arrays.copyOf(sheet, kept);
			assertThatThrownBy(() -> WithdrawalSheet.read(broken, 5)).isInstanceOf(BusinessException.class)
				.hasMessageContaining("could not be read");
		}
	}

	private static List<List<String>> rows(byte[] file) throws Exception {
		try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(file))) {
			return workbook.getFirstSheet().read().stream()
				.map(row -> IntStream.range(0, row.getCellCount()).mapToObj(row::getCellText).toList())
				.toList();
		}
	}

}
