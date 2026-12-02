(require '[settlement.client :as client]
         '[settlement.server :as server]
         '[settlement.world :as world])
(import '[java.net InetAddress ServerSocket])

(let [original world/add-player
      starts {9021 [96 87] 9022 [62 80]}]
  (with-redefs [world/add-player
                (fn [id name team]
                  (when (original id name team)
                    (when-let [[x y] (starts id)]
                      (dosync
                        (alter world/world update-in [:players id] assoc :x x :y y)))
                    true))]
    (with-open [listener (ServerSocket. 0 16 (InetAddress/getLoopbackAddress))]
      (let [worker (future (server/serve! listener))
            conn (client/connect "127.0.0.1" (.getLocalPort listener))
            request #(client/request conn %)
            move (fn [direction] (request {:type :move :player-id 9021 :direction direction}))
            actor #(get-in (request {:type :state}) [:world :players 9021])]
        (try
          (assert (= :ok (:status (request {:type :register :client-kind :human
                                           :player-id 9021 :name "Canyon check"}))))
          (assert (= :blue (:team (actor))))
          (doseq [[direction y] (concat (map #(vector :down %) (range 88 92))
                                        (map #(vector :up %) (range 90 86 -1)))]
            (assert (= :ok (:status (move direction))))
            (assert (= [96 y] ((juxt :x :y) (actor)))))
          (dosync (alter world/world update-in [:players 9021] assoc :x 85 :y 82))
          (assert (= :ok (:status (move :down))))
          (assert (= :object-blocked (:code (move :right))))
          (assert (= :ok (:status (move :down))))
          (assert (= [85 84] ((juxt :x :y) (actor))))
          (dosync (alter world/world update-in [:players 9021] assoc :x 62 :y 80))
          (doseq [x (range 63 73)]
            (assert (= :ok (:status (move :right))))
            (assert (= [x 80] ((juxt :x :y) (actor))))
            (when (= x 67)
              (assert (= :object-blocked (:code (move :up))))))
          (doseq [x (range 71 61 -1)]
            (assert (= :ok (:status (move :left))))
            (assert (= [x 80] ((juxt :x :y) (actor)))))
          (dosync (alter world/world update-in [:players 9021] assoc :x 23 :y 25))
          (println "Blue: bridge, ascent, descent, arch and support collision verified")
          (let [process (doto (ProcessBuilder. ["swipl" "-q" "-s" "scripts/check_canyon_system_path.pl"])
                          (.inheritIO))]
            (.put (.environment process) "SETTLEMENT_PORT" (str (.getLocalPort listener)))
            (assert (zero? (.waitFor (.start process)))))
          (finally
            (client/close-connection conn)
            (.close listener)
            (deref worker 3000 nil)))))))
(shutdown-agents)
