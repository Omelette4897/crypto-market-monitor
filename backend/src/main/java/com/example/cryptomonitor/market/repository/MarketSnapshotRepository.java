package com.example.cryptomonitor.market.repository;

import com.example.cryptomonitor.market.entity.MarketSnapshot;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.QueryHints;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.time.Instant;
import org.springframework.data.domain.Pageable;

/** 観測の保存と、参照API向けの最新・期間検索を担当する。 */
public interface MarketSnapshotRepository extends JpaRepository<MarketSnapshot, Long> {
    /**
     * 市場ごとに時刻・ID降順の順位を付け、先頭だけを返す。全行に対する相関検索を避ける。
     * Hibernate 6の派生テーブルとウィンドウ関数を使用する（実行DBはMySQL 8.4）。
     * 履歴はfetch joinで同時取得し、DTO変換時の追加SELECTを防ぐ。SUCCESS条件は付けない。
     * 検索の実行時間にも上限を設ける。接続プールの借用待ち時間とは別の制御。
     */
    @Query("""
        select marketSnapshot from MarketSnapshot marketSnapshot
        join fetch marketSnapshot.collectionRun collectionRun
        join (
            select candidateSnapshot.id as snapshotId,
                   row_number() over (
                       partition by candidateRun.exchange, candidateRun.symbol
                       order by candidateSnapshot.observedAt desc, candidateSnapshot.id desc
                   ) as marketRank
            from MarketSnapshot candidateSnapshot
            join candidateSnapshot.collectionRun candidateRun
            where (:exchange is null or candidateRun.exchange = :exchange)
              and (:symbol is null or candidateRun.symbol = :symbol)
        ) rankedSnapshot on rankedSnapshot.snapshotId = marketSnapshot.id
                         and rankedSnapshot.marketRank = 1
        order by collectionRun.exchange asc, collectionRun.symbol asc
        """)
    @QueryHints(@QueryHint(name = "jakarta.persistence.query.timeout", value = "5000"))
    List<MarketSnapshot> findLatestByMarket(@Param("exchange") String exchange, @Param("symbol") String symbol);

    /** 最新側から上限+1件だけ読む。ManyToOneのfetch joinでありコレクションのページングではない。 */
    @Query("""
        select marketSnapshot from MarketSnapshot marketSnapshot
        join fetch marketSnapshot.collectionRun collectionRun
        where collectionRun.exchange = :exchange and collectionRun.symbol = :symbol
          and marketSnapshot.observedAt >= :rangeStart and marketSnapshot.observedAt < :rangeEnd
        order by marketSnapshot.observedAt desc, marketSnapshot.id desc
        """)
    List<MarketSnapshot> findHistoryInRange(@Param("exchange") String exchange, @Param("symbol") String symbol,
            @Param("rangeStart") Instant rangeStart, @Param("rangeEnd") Instant rangeEnd, Pageable pageable);

    /** 一覧上限を適用せず、同期間の全観測をDBで集計する。0件のSUM/MIN/MAXはnull。 */
    @Query("""
        select count(marketSnapshot) as observationCount,
               sum(marketSnapshot.askPrice - marketSnapshot.bidPrice) as totalSpread,
               min(marketSnapshot.askPrice - marketSnapshot.bidPrice) as minimumSpread,
               max(marketSnapshot.askPrice - marketSnapshot.bidPrice) as maximumSpread
        from MarketSnapshot marketSnapshot join marketSnapshot.collectionRun collectionRun
        where collectionRun.exchange = :exchange and collectionRun.symbol = :symbol
          and marketSnapshot.observedAt >= :rangeStart and marketSnapshot.observedAt < :rangeEnd
        """)
    SpreadAggregate aggregateSpreadsInRange(@Param("exchange") String exchange, @Param("symbol") String symbol,
            @Param("rangeStart") Instant rangeStart, @Param("rangeEnd") Instant rangeEnd);
}
