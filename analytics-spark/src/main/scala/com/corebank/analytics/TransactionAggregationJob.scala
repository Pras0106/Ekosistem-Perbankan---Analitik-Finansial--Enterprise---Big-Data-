package com.corebank.analytics

import org.apache.spark.sql.{DataFrame, SaveMode, SparkSession}
import org.apache.spark.sql.expressions.Window
import org.apache.spark.sql.functions._

/**
 * Apache Spark ETL job that extracts immutable double-entry ledger data from Oracle 23ai,
 * computes 1-hour rolling window velocity metrics and daily cashflow aggregations,
 * and loads enriched staging rows into PostgreSQL (raw_transaction_metrics).
 */
object TransactionAggregationJob {

  def main(args: Array[String]): Unit = {
    val oracleUrl = sys.env.getOrElse("ORACLE_JDBC_URL", "jdbc:oracle:thin:@//localhost:1521/FREEPDB1")
    val oracleUser = sys.env.getOrElse("ORACLE_USER", "corebank")
    val oraclePassword = sys.env.getOrElse("ORACLE_PASSWORD", "CoreBankPassword123!")

    val pgUrl = sys.env.getOrElse("POSTGRES_JDBC_URL", "jdbc:postgresql://localhost:5432/corebank_analytics")
    val pgUser = sys.env.getOrElse("POSTGRES_USER", "analytics")
    val pgPassword = sys.env.getOrElse("POSTGRES_PASSWORD", "AnalyticsPassword123!")

    val spark = SparkSession.builder()
      .appName("CoreBankingTransactionAggregation")
      .master(sys.env.getOrElse("SPARK_MASTER", "local[*]"))
      .config("spark.sql.session.timeZone", "UTC")
      .getOrCreate()

    try {
      val oracleProps = new Properties()
      oracleProps.put("user", oracleUser)
      oracleProps.put("password", oraclePassword)
      oracleProps.put("driver", "oracle.jdbc.OracleDriver")
      oracleProps.put("fetchsize", "5000")

      val pgProps = new Properties()
      pgProps.put("user", pgUser)
      pgProps.put("password", pgPassword)
      pgProps.put("driver", "org.postgresql.Driver")

      val accountsDf = readOracleTable(spark, oracleUrl, "ACCOUNTS", oracleProps)
        .select(
          col("ID").as("acc_id"),
          col("ACCOUNT_NUMBER").as("account_number"),
          col("ACCOUNT_CATEGORY").as("account_category"),
          col("CURRENCY").as("currency")
        )

      val transactionsDf = readOracleTable(spark, oracleUrl, "TRANSACTIONS", oracleProps)
        .filter(col("STATUS") === "COMPLETED")
        .select(
          col("ID").as("tx_id"),
          col("REFERENCE_NUMBER").as("reference_number"),
          col("TRANSACTION_TYPE").as("transaction_type"),
          col("STATUS").as("transaction_status"),
          col("CREATED_AT").as("tx_timestamp")
        )

      val ledgerEntriesDf = readOracleTable(spark, oracleUrl, "LEDGER_ENTRIES", oracleProps)
        .select(
          col("ID").as("entry_id"),
          col("TRANSACTION_ID").as("transaction_id"),
          col("ACCOUNT_ID").as("account_id"),
          col("ENTRY_TYPE").as("entry_type"),
          col("AMOUNT").cast("decimal(19,4)").as("amount"),
          col("BALANCE_AFTER").cast("decimal(19,4)").as("balance_after")
        )

      // Join ledger entries with transactions and accounts
      val joinedDf = ledgerEntriesDf
        .join(transactionsDf, ledgerEntriesDf("transaction_id") === transactionsDf("tx_id"), "inner")
        .join(accountsDf, ledgerEntriesDf("account_id") === accountsDf("acc_id"), "inner")
        .withColumn("tx_date", to_date(col("tx_timestamp")))
        .withColumn("tx_epoch_sec", unix_timestamp(col("tx_timestamp")))

      // 1-hour (3600 seconds) rolling window per account for velocity / frequency metrics
      val rolling1hWindow = Window
        .partitionBy("account_id")
        .orderBy(col("tx_epoch_sec"))
        .rangeBetween(-3600L, 0L)

      val enrichedMetricsDf = joinedDf
        .withColumn("tx_count_1h", count(col("entry_id")).over(rolling1hWindow))
        .withColumn("tx_volume_1h", sum(col("amount")).over(rolling1hWindow).cast("decimal(19,4)"))
        .withColumn("extracted_at", current_timestamp())
        .select(
          col("entry_id"),
          col("transaction_id"),
          col("reference_number"),
          col("transaction_type"),
          col("transaction_status"),
          col("account_id"),
          col("account_number"),
          col("account_category"),
          col("currency"),
          col("entry_type"),
          col("amount"),
          col("balance_after"),
          col("tx_count_1h"),
          col("tx_volume_1h"),
          col("tx_timestamp"),
          col("tx_date"),
          col("extracted_at")
        )

      // Compute daily cashflow summary in Spark for operational visibility
      val dailyCashflowPreview = enrichedMetricsDf
        .filter(col("account_category") === "CUSTOMER")
        .groupBy(col("tx_date"), col("currency"))
        .agg(
          sum(when(col("entry_type") === "DEBIT", col("amount")).otherwise(lit(0))).as("total_debit"),
          sum(when(col("entry_type") === "CREDIT", col("amount")).otherwise(lit(0))).as("total_credit"),
          countDistinct(col("transaction_id")).as("tx_count")
        )
        .orderBy(col("tx_date").desc, col("currency"))

      println("=== Spark Daily Customer Cashflow Aggregation Preview ===")
      dailyCashflowPreview.show(20, truncate = false)

      // Persist staging dataset to PostgreSQL preserving existing table schema/indexes
      enrichedMetricsDf.write
        .mode(SaveMode.Overwrite)
        .option("truncate", "true")
        .jdbc(pgUrl, "raw_transaction_metrics", pgProps)

      println(s"Successfully wrote ${enrichedMetricsDf.count()} rows to PostgreSQL table raw_transaction_metrics.")
    } finally {
      spark.stop()
    }
  }

  private def readOracleTable(
      spark: SparkSession,
      jdbcUrl: String,
      tableName: String,
      props: Properties
  ): DataFrame = {
    spark.read
      .option("numPartitions", "4")
      .jdbc(jdbcUrl, tableName, props)
  }
}
