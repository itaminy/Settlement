(require '[settlement.landscape :as landscape]
         '[settlement.layout :as layout]
         '[settlement.server :as server]
         '[settlement.world :as world])
(import '[java.net InetAddress ServerSocket]
        '[java.util.concurrent TimeUnit])

(def commands
  {"smoke" ["-s" "prolog/smoke_test.pl" "--" "9001"]
   "bench" ["-s" "scripts/benchmark_world_v3.pl"]
   "stairs" ["-s" "scripts/check_mountain_stairs.pl"]
   "southern" ["-s" "scripts/check_southern_path.pl" "--"]
   "match" ["-s" "prolog/settlement_bot.pl" "--" "9002" "8000" "1200"]})

(defn southern-arguments []
  (assert (seq layout/southern-field) "Select World V7.1")
  (let [nearest (fn [[ox oy] cells]
                  (first (sort-by (fn [[x y]] [(+ (abs (- x ox)) (abs (- y oy))) x y]) cells)))
        sites [[:mountain [6 84]] [:canyon [88 91]]]
        select (fn [kind target wall?]
                 (let [p (nearest target (for [[p cell] layout/southern-field
                                                :when (and (= kind (:kind cell))
                                                           (if wall? (:blocked cell)
                                                               (nil? (layout/initial-objects p))))]
                                            p))]
                   (assert p [kind target wall?])
                   p))
        banks (for [oasis landscape/oasis-sites
                    :let [shore (nearest oasis (for [p (landscape/cells)
                                                     :when (and (nil? (layout/initial-objects p))
                                                                (some landscape/wet-cells (layout/neighbors p)))]
                                                 p))]
                    :when shore]
                shore)]
    (assert (= (count landscape/oasis-sites) (count banks)))
    (mapv str (mapcat identity (concat (map (fn [[k p]] (select k p false)) sites)
                                      banks
                                      (map (fn [[k p]] (select k p true)) sites))))))

(defn run-prolog [mode]
  (when-not (contains? commands mode)
    (throw (ex-info "Choose smoke, bench, stairs, southern or match" {:mode mode})))
  (with-open [listener (ServerSocket. 0 16 (InetAddress/getLoopbackAddress))]
    (let [acceptor (future (server/serve! listener))
          args (cond-> (commands mode) (= mode "southern") (into (southern-arguments)))
          process (ProcessBuilder. (into ["swipl.exe" "-q"] args))]
      (try
        (.put (.environment process) "SETTLEMENT_PORT" (str (.getLocalPort listener)))
        (.inheritIO process)
        (let [started (System/nanoTime)
              child (.start process)]
          (if (.waitFor child (case mode "match" 1225 "stairs" 180 30) TimeUnit/SECONDS)
            (let [{:keys [match objects bandit-stats]} (world/get-world)
                  code (.exitValue child)]
              (println (cond-> {:elapsed-seconds (/ (- (System/nanoTime) started) 1e9) :match match}
                         (= mode "match")
                         (assoc :bandit-stats bandit-stats :red-buildings
                                (frequencies (for [{:keys [type team kind]} (vals objects)
                                                   :when (and (= type :building) (= team :red))]
                                               kind)))))
              (if (and (= mode "match") (not= :red (:winner match))) 1 code))
            (do (.destroyForcibly child) 124)))
        (finally (.close listener) (deref acceptor 3000 nil))))))

(try
  (System/exit (run-prolog (first *command-line-args*)))
  (finally (shutdown-agents)))
