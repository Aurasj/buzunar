package ro.buzunar

import java.time.LocalDate

val inboxHeader=listOf("ID","Date","Type","RON","Category","Title","Note","LoanID","Due")
data class Batch(val entries:List<Entry>, val rejected:List<Int>,val review:List<Entry> = emptyList())

// Dot only appends rows. A local receipt survives edits and deletions.
fun parseInbox(rows:List<List<String>>,seen:Set<String>,existing:List<Entry>,today:LocalDate):Batch {
    val accepted=mutableListOf<Entry>()
    val review=mutableListOf<Entry>()
    val invalid=mutableListOf<Int>()
    val ids=seen.toMutableSet()
    val ledger=existing.toMutableList()
    rows.forEachIndexed { index,cells ->
        val v=List(9){ cells.getOrNull(it).orEmpty().trim() }
        if(v.all{it.isBlank()})return@forEachIndexed
        val id="dot-"+v[0]
        if(id in ids)return@forEachIndexed
        try {
            require(v[0].matches(Regex("[a-zA-Z0-9_-]{1,100}")))
            require(v.all{it.length<=1000})
            val date=LocalDate.parse(v[1])
            require(date<=today && date.year>=1900)
            val amount=requireNotNull(parseAmount(v[3]))
            require(amount>0)
            val type=v[2]
            val repayment=type=="Paid"||type=="Received"
            val loan=type=="Lent"||type=="Borrowed"
            require(loan||repayment||type=="Income"||type=="Expense")
            val parent=if(repayment){
                val p=ledger.single{it.id==v[7]}
                require(p.kind==if(type=="Paid")"Borrowed" else "Lent")
                require(ledger.validRepayment(p,v[1],amount,null))
                p
            } else null
            if(!repayment)require(v[7].isEmpty())
            if(v[8].isNotEmpty())require(loan && LocalDate.parse(v[8])>=date)
            val cat=if(loan||repayment)"Loan" else v[4].ifBlank{"Other"}
            require(!loan||v[5].isNotBlank())
            val e=Entry(id,v[1],type,amount,parent?.title?:v[5].ifBlank{cat},cat,v[6],parent?.id?:"",v[8])
            require(ledger.none{it.id==id})
            if(ledger.any{it.matchesPurchase(e)})review.add(e)
            else {ledger.add(e);accepted.add(e)}
            ids.add(id)
        }catch(e:Exception){invalid.add(index+2)}
    }
    return Batch(accepted,invalid,review)
}
