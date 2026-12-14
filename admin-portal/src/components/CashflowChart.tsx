"use client";

import {
  BarChart,
  Bar,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Legend,
  ResponsiveContainer,
} from "recharts";
import { CashflowSummaryItem } from "@/types/banking";

interface CashflowChartProps {
  data: CashflowSummaryItem[];
}

export function CashflowChart({ data }: CashflowChartProps) {
  if (data.length === 0) {
    return (
      <div className="h-72 flex items-center justify-center text-sm text-slate-500 border border-dashed border-slate-200 rounded-lg">
        No daily cashflow metrics available yet. Run the Spark + Pandas pipeline to populate.
      </div>
    );
  }

  const chartData = data.map((item) => ({
    label: `${item.summary_date} (${item.currency})`,
    CREDIT: item.total_credit,
    DEBIT: item.total_debit,
    NET: item.net_volume,
  }));

  return (
    <div className="h-80 w-full">
      <ResponsiveContainer width="100%" height="100%">
        <BarChart
          data={chartData}
          margin={{ top: 12, right: 16, left: 16, bottom: 8 }}
        >
          <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
          <XAxis dataKey="label" tick={{ fontSize: 12, fill: "#475569" }} />
          <YAxis tick={{ fontSize: 12, fill: "#475569" }} />
          <Tooltip
            formatter={(value: number) =>
              new Intl.NumberFormat("en-US", {
                maximumFractionDigits: 2,
              }).format(value)
            }
          />
          <Legend />
          <Bar dataKey="CREDIT" name="Credit (Inflow)" fill="#10b981" radius={[4, 4, 0, 0]} />
          <Bar dataKey="DEBIT" name="Debit (Outflow)" fill="#f43f5e" radius={[4, 4, 0, 0]} />
        </BarChart>
      </ResponsiveContainer>
    </div>
  );
}
